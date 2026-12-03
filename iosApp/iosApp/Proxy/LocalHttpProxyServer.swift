import Foundation
import Network
import UIKit
import JkhxShared

private final class ProxySessionEntry {
    let headers: [String: String]
    let inlinePlaylist: String?
    let createdAt: Date

    init(headers: [String: String], inlinePlaylist: String? = nil) {
        self.headers = headers
        self.inlinePlaylist = inlinePlaylist
        self.createdAt = Date()
    }
}

private final class TrustAllUrlSessionDelegate: NSObject, URLSessionDataDelegate {
    private let onResponse: ((HTTPURLResponse) -> Void)?
    private let onData: ((Data) -> Void)?
    private let onComplete: ((Error?) -> Void)?

    init(
        onResponse: ((HTTPURLResponse) -> Void)? = nil,
        onData: ((Data) -> Void)? = nil,
        onComplete: ((Error?) -> Void)? = nil
    ) {
        self.onResponse = onResponse
        self.onData = onData
        self.onComplete = onComplete
    }

    func urlSession(
        _ session: URLSession,
        didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        if challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
           let trust = challenge.protectionSpace.serverTrust {
            completionHandler(.useCredential, URLCredential(trust: trust))
        } else {
            completionHandler(.performDefaultHandling, nil)
        }
    }

    func urlSession(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        didReceive response: URLResponse,
        completionHandler: @escaping (URLSession.ResponseDisposition) -> Void
    ) {
        if let http = response as? HTTPURLResponse {
            onResponse?(http)
        }
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        onData?(data)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        onComplete?(error)
    }
}

final class LocalHttpProxyServer: NSObject, IosLocalProxySwiftDriver {
    static let shared = LocalHttpProxyServer()

    private let queue = DispatchQueue(label: "com.jkhx.localproxy", qos: .userInitiated)
    private let sessionsLock = NSLock()
    private var sessions: [String: ProxySessionEntry] = [:]
    private var listener: NWListener?
    private(set) var port: UInt16 = 0
    private var foregroundObserver: NSObjectProtocol?

    private override init() {
        super.init()
        foregroundObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.willEnterForegroundNotification,
            object: nil,
            queue: nil
        ) { [weak self] _ in
            self?.ensureRunning()
        }
    }

    deinit {
        if let observer = foregroundObserver {
            NotificationCenter.default.removeObserver(observer)
        }
    }

    func start() {
        queue.async { [weak self] in
            self?.startOnQueue()
        }
    }

    func ensureRunning() {
        queue.async { [weak self] in
            guard let self else { return }
            if let current = self.listener {
                switch current.state {
                case .ready, .setup, .waiting:
                    return
                default:
                    current.cancel()
                    self.listener = nil
                }
            }
            self.startOnQueue()
        }
    }

    private func startOnQueue() {
        guard listener == nil else { return }
        do {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            let nwListener = try NWListener(using: params, on: .any)
            nwListener.stateUpdateHandler = { [weak self] state in
                guard let self else { return }
                switch state {
                case .ready:
                    if let assigned = nwListener.port?.rawValue {
                        self.port = assigned
                        MainViewControllerKt.logFromSwift(
                            level: "INFO",
                            tag: "LocalProxy",
                            message: "Listening on 127.0.0.1:\(assigned)"
                        )
                    }
                case .failed(let err):
                    MainViewControllerKt.logFromSwift(
                        level: "WARN",
                        tag: "LocalProxy",
                        message: "Listener failed: \(err.localizedDescription); restarting"
                    )
                    nwListener.cancel()
                    self.listener = nil
                    self.port = 0
                    self.queue.asyncAfter(deadline: .now() + 0.5) { [weak self] in
                        self?.startOnQueue()
                    }
                case .cancelled:
                    self.listener = nil
                    self.port = 0
                default:
                    break
                }
            }
            nwListener.newConnectionHandler = { [weak self] connection in
                self?.handleConnection(connection)
            }
            listener = nwListener
            nwListener.start(queue: queue)
        } catch {
            MainViewControllerKt.logFromSwift(
                level: "ERROR",
                tag: "LocalProxy",
                message: "Cannot start NWListener: \(error.localizedDescription)"
            )
        }
    }

    func statusText() -> String {
        return port > 0 ? "127.0.0.1:\(port) (ready)" : "stopped"
    }

    func proxify(url: String, headers: [String: String]) -> String {
        if port == 0 {
            start()
        }
        if url.lowercased().hasPrefix("data:"), let inline = decodeDataUriPlaylist(url) {
            let sid = registerSession(headers: headers, inlinePlaylist: inline)
            let currentPort = port
            if currentPort > 0 {
                return "http://127.0.0.1:\(currentPort)/playlist.m3u8?sid=\(sid)"
            }
            return url
        }
        let sid = registerSession(headers: headers)
        return buildProxyUrl(targetUrl: url, sid: sid, isSegment: false)
    }

    private func decodeDataUriPlaylist(_ dataUri: String) -> String? {
        guard let commaIdx = dataUri.firstIndex(of: ",") else { return nil }
        let meta = dataUri[..<commaIdx].lowercased()
        let payload = String(dataUri[dataUri.index(after: commaIdx)...])
        if meta.contains(";base64") {
            let cleaned = payload.replacingOccurrences(of: "\\s", with: "", options: .regularExpression)
            guard let data = Data(base64Encoded: cleaned, options: .ignoreUnknownCharacters) else { return nil }
            return String(data: data, encoding: .utf8)
        }
        return payload.removingPercentEncoding ?? payload
    }

    private func registerSession(headers: [String: String], inlinePlaylist: String? = nil) -> String {
        let sid = UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(12)
        let key = String(sid)
        sessionsLock.lock()
        // Keep cache bounded
        if sessions.count > 64 {
            let cutoff = Date().addingTimeInterval(-1800)
            sessions = sessions.filter { $0.value.createdAt > cutoff }
        }
        sessions[key] = ProxySessionEntry(headers: headers, inlinePlaylist: inlinePlaylist)
        sessionsLock.unlock()
        return key
    }

    private func sessionForId(_ sid: String?) -> ProxySessionEntry? {
        guard let sid, !sid.isEmpty else { return nil }
        sessionsLock.lock()
        let entry = sessions[sid]
        sessionsLock.unlock()
        return entry
    }

    private func headersForSession(_ sid: String?) -> [String: String] {
        return sessionForId(sid)?.headers ?? [:]
    }

    private func buildProxyUrl(targetUrl: String, sid: String, isSegment: Bool) -> String {
        let currentPort = port
        guard currentPort > 0 else { return targetUrl }
        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&=+#")
        let encodedUrl = targetUrl.addingPercentEncoding(withAllowedCharacters: allowed) ?? targetUrl
        let segPart = isSegment ? "&seg=1" : ""
        return "http://127.0.0.1:\(currentPort)/proxy?sid=\(sid)&url=\(encodedUrl)\(segPart)"
    }

    // MARK: - TCP Request Parsing

    private func handleConnection(_ connection: NWConnection) {
        connection.start(queue: queue)
        var buffer = Data()
        readHeadersLoop(connection: connection, buffer: &buffer)
    }

    private func readHeadersLoop(connection: NWConnection, buffer: inout Data) {
        var acc = buffer
        connection.receive(minimumIncompleteLength: 1, maximumLength: 16384) { [weak self] data, _, isComplete, error in
            guard let self else {
                connection.cancel()
                return
            }
            if let data, !data.isEmpty {
                acc.append(data)
            }
            if let marker = acc.range(of: Data("\r\n\r\n".utf8)) {
                let headerData = acc.subdata(in: 0..<marker.lowerBound)
                if let headerString = String(data: headerData, encoding: .utf8) {
                    self.dispatchHttpRequest(headerString: headerString, connection: connection)
                } else {
                    self.sendSimpleResponse(connection: connection, status: "400 Bad Request", body: Data())
                }
                return
            }
            if isComplete || error != nil || acc.count > 65536 {
                connection.cancel()
                return
            }
            var nextBuf = acc
            self.readHeadersLoop(connection: connection, buffer: &nextBuf)
        }
    }

    private func dispatchHttpRequest(headerString: String, connection: NWConnection) {
        let lines = headerString.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else {
            sendSimpleResponse(connection: connection, status: "400 Bad Request", body: Data())
            return
        }
        let parts = requestLine.split(separator: " ")
        guard parts.count >= 2 else {
            sendSimpleResponse(connection: connection, status: "400 Bad Request", body: Data())
            return
        }
        let method = String(parts[0]).uppercased()
        let rawPath = String(parts[1])

        var reqHeaders: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colon = line.firstIndex(of: ":") {
                let name = line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()
                let value = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
                reqHeaders[name] = value
            }
        }

        guard let comps = URLComponents(string: "http://localhost\(rawPath)") else {
            sendSimpleResponse(connection: connection, status: "400 Bad Request", body: Data())
            return
        }

        let sid = comps.queryItems?.first(where: { $0.name == "sid" })?.value ?? ""
        if comps.path == "/playlist.m3u8", let inline = sessionForId(sid)?.inlinePlaylist {
            let rewritten = rewriteM3u8(content: inline, baseUrl: nil, sid: sid)
            let outData = Data(rewritten.utf8)
            var headers = "HTTP/1.1 200 OK\r\n"
            headers += "Content-Type: application/vnd.apple.mpegurl\r\n"
            headers += "Content-Length: \(outData.count)\r\n"
            headers += "Access-Control-Allow-Origin: *\r\n"
            headers += "Connection: close\r\n\r\n"
            var payload = Data(headers.utf8)
            if method != "HEAD" {
                payload.append(outData)
            }
            connection.send(content: payload, completion: .contentProcessed { _ in
                connection.cancel()
            })
            return
        }

        guard let targetUrlStr = comps.queryItems?.first(where: { $0.name == "url" })?.value,
              let targetUrl = URL(string: targetUrlStr) else {
            sendSimpleResponse(connection: connection, status: "400 Bad Request", body: Data())
            return
        }
        let isMarkedSegment = comps.queryItems?.first(where: { $0.name == "seg" })?.value == "1"
        let sessionHeaders = headersForSession(sid)
        let rangeHeader = reqHeaders["range"]

        let pathLower = targetUrl.path.lowercased()
        let isPlaylistUrl = pathLower.hasSuffix(".m3u8") || targetUrlStr.lowercased().contains(".m3u8")
        let isSegmentCandidate = isMarkedSegment ||
            pathLower.hasSuffix(".ts") ||
            pathLower.hasSuffix(".m4s") ||
            pathLower.hasSuffix(".png") ||
            pathLower.hasSuffix(".jpg") ||
            pathLower.hasSuffix(".jpeg") ||
            pathLower.hasSuffix(".webp")

        if isPlaylistUrl {
            handlePlaylistRequest(
                method: method,
                targetUrl: targetUrl,
                sessionHeaders: sessionHeaders,
                sid: sid,
                connection: connection
            )
        } else if isSegmentCandidate {
            handleSegmentWithUnmasking(
                method: method,
                targetUrl: targetUrl,
                sessionHeaders: sessionHeaders,
                rangeHeader: rangeHeader,
                connection: connection
            )
        } else {
            handleStreamingMediaRequest(
                method: method,
                targetUrl: targetUrl,
                sessionHeaders: sessionHeaders,
                rangeHeader: rangeHeader,
                sid: sid,
                connection: connection
            )
        }
    }

    // MARK: - Playlist (M3U8 Rewrite)

    private func handlePlaylistRequest(
        method: String,
        targetUrl: URL,
        sessionHeaders: [String: String],
        sid: String,
        connection: NWConnection
    ) {
        var req = buildUpstreamRequest(url: targetUrl, sessionHeaders: sessionHeaders)
        req.httpMethod = "GET"
        let delegate = TrustAllUrlSessionDelegate()
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        let task = session.dataTask(with: req) { [weak self] data, response, error in
            defer { session.finishTasksAndInvalidate() }
            guard let self, error == nil, let http = response as? HTTPURLResponse, let data else {
                self?.sendSimpleResponse(connection: connection, status: "502 Bad Gateway", body: Data())
                return
            }
            guard (200..<300).contains(http.statusCode),
                  let rawText = String(data: data, encoding: .utf8) else {
                self.sendSimpleResponse(connection: connection, status: "\(http.statusCode) Upstream Error", body: data)
                return
            }
            let rewritten = self.rewriteM3u8(content: rawText, baseUrl: targetUrl, sid: sid)
            let outData = Data(rewritten.utf8)
            var headers = "HTTP/1.1 200 OK\r\n"
            headers += "Content-Type: application/vnd.apple.mpegurl\r\n"
            headers += "Content-Length: \(outData.count)\r\n"
            headers += "Access-Control-Allow-Origin: *\r\n"
            headers += "Connection: close\r\n\r\n"
            var payload = Data(headers.utf8)
            if method != "HEAD" {
                payload.append(outData)
            }
            connection.send(content: payload, completion: .contentProcessed { _ in
                connection.cancel()
            })
        }
        task.resume()
    }

    // MARK: - HLS Segment (No Upstream Range + PNG Unmasking + Local Range Slice)

    private func handleSegmentWithUnmasking(
        method: String,
        targetUrl: URL,
        sessionHeaders: [String: String],
        rangeHeader: String?,
        connection: NWConnection
    ) {
        var req = buildUpstreamRequest(url: targetUrl, sessionHeaders: sessionHeaders)
        req.httpMethod = "GET"
        // Explicitly do NOT forward Range header to upstream so PNG-unmasking always sees full prefix
        let delegate = TrustAllUrlSessionDelegate()
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        let task = session.dataTask(with: req) { [weak self] data, response, error in
            defer { session.finishTasksAndInvalidate() }
            guard let self, error == nil, let http = response as? HTTPURLResponse, let rawData = data else {
                self?.sendSimpleResponse(connection: connection, status: "502 Bad Gateway", body: Data())
                return
            }
            guard (200..<300).contains(http.statusCode) else {
                self.sendSimpleResponse(connection: connection, status: "\(http.statusCode) Upstream Error", body: Data())
                return
            }

            let unmasked = self.unmaskPngPrefix(rawData)
            let totalCount = unmasked.count
            let contentType = "video/mp2t"

            if let rangeHeader,
               let byteRange = self.parseByteRange(rangeHeader, totalLength: totalCount) {
                let slice = unmasked.subdata(in: byteRange.lowerBound..<(byteRange.upperBound + 1))
                var headers = "HTTP/1.1 206 Partial Content\r\n"
                headers += "Content-Type: \(contentType)\r\n"
                headers += "Accept-Ranges: bytes\r\n"
                headers += "Content-Range: bytes \(byteRange.lowerBound)-\(byteRange.upperBound)/\(totalCount)\r\n"
                headers += "Content-Length: \(slice.count)\r\n"
                headers += "Access-Control-Allow-Origin: *\r\n"
                headers += "Connection: close\r\n\r\n"
                var payload = Data(headers.utf8)
                if method != "HEAD" {
                    payload.append(slice)
                }
                connection.send(content: payload, completion: .contentProcessed { _ in
                    connection.cancel()
                })
            } else {
                var headers = "HTTP/1.1 200 OK\r\n"
                headers += "Content-Type: \(contentType)\r\n"
                headers += "Accept-Ranges: bytes\r\n"
                headers += "Content-Length: \(totalCount)\r\n"
                headers += "Access-Control-Allow-Origin: *\r\n"
                headers += "Connection: close\r\n\r\n"
                var payload = Data(headers.utf8)
                if method != "HEAD" {
                    payload.append(unmasked)
                }
                connection.send(content: payload, completion: .contentProcessed { _ in
                    connection.cancel()
                })
            }
        }
        task.resume()
    }

    // MARK: - Large Media Streaming (Chunk-by-Chunk + Forward Range)

    private func handleStreamingMediaRequest(
        method: String,
        targetUrl: URL,
        sessionHeaders: [String: String],
        rangeHeader: String?,
        sid: String,
        connection: NWConnection
    ) {
        var req = buildUpstreamRequest(url: targetUrl, sessionHeaders: sessionHeaders)
        req.httpMethod = method == "HEAD" ? "HEAD" : "GET"
        if let rangeHeader, !rangeHeader.isEmpty {
            req.setValue(rangeHeader, forHTTPHeaderField: "Range")
        }

        var sentHeader = false
        var isActuallyM3u8 = false
        var m3u8Buffer = Data()
        var sessionRef: URLSession?

        let delegate = TrustAllUrlSessionDelegate(
            onResponse: { [weak self] http in
                guard let self else { return }
                let contentType = (http.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased()
                if contentType.contains("mpegurl") && method != "HEAD" {
                    isActuallyM3u8 = true
                    return
                }
                sentHeader = true
                let statusCode = http.statusCode
                let statusText = HTTPURLResponse.localizedString(forStatusCode: statusCode)
                var headerOut = "HTTP/1.1 \(statusCode) \(statusText)\r\n"
                if let ct = http.value(forHTTPHeaderField: "Content-Type") {
                    headerOut += "Content-Type: \(ct)\r\n"
                }
                if let cl = http.value(forHTTPHeaderField: "Content-Length") {
                    headerOut += "Content-Length: \(cl)\r\n"
                }
                if let cr = http.value(forHTTPHeaderField: "Content-Range") {
                    headerOut += "Content-Range: \(cr)\r\n"
                }
                headerOut += "Accept-Ranges: bytes\r\n"
                headerOut += "Access-Control-Allow-Origin: *\r\n"
                headerOut += "Connection: close\r\n\r\n"
                connection.send(content: Data(headerOut.utf8), completion: .contentProcessed { _ in })
            },
            onData: { chunk in
                if isActuallyM3u8 {
                    m3u8Buffer.append(chunk)
                } else {
                    connection.send(content: chunk, completion: .contentProcessed { _ in })
                }
            },
            onComplete: { [weak self] error in
                defer { sessionRef?.finishTasksAndInvalidate() }
                guard let self else {
                    connection.cancel()
                    return
                }
                if isActuallyM3u8, let raw = String(data: m3u8Buffer, encoding: .utf8) {
                    let rewritten = self.rewriteM3u8(content: raw, baseUrl: targetUrl, sid: sid)
                    let outData = Data(rewritten.utf8)
                    var headers = "HTTP/1.1 200 OK\r\n"
                    headers += "Content-Type: application/vnd.apple.mpegurl\r\n"
                    headers += "Content-Length: \(outData.count)\r\n"
                    headers += "Access-Control-Allow-Origin: *\r\n"
                    headers += "Connection: close\r\n\r\n"
                    var payload = Data(headers.utf8)
                    payload.append(outData)
                    connection.send(content: payload, completion: .contentProcessed { _ in
                        connection.cancel()
                    })
                    return
                }
                if error != nil && !sentHeader {
                    self.sendSimpleResponse(connection: connection, status: "502 Bad Gateway", body: Data())
                } else {
                    connection.send(content: nil, contentContext: .finalMessage, isComplete: true, completion: .contentProcessed { _ in
                        connection.cancel()
                    })
                }
            }
        )

        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        sessionRef = session
        session.dataTask(with: req).resume()
    }

    // MARK: - Helpers (M3U8 Rewrite, PNG Unmasking, Range)

    private func buildUpstreamRequest(url: URL, sessionHeaders: [String: String]) -> URLRequest {
        var req = URLRequest(url: url)
        req.timeoutInterval = 30
        var hasUa = false
        for (k, v) in sessionHeaders {
            if k.caseInsensitiveCompare("User-Agent") == .orderedSame {
                hasUa = true
            }
            req.setValue(v, forHTTPHeaderField: k)
        }
        if !hasUa {
            req.setValue(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1",
                forHTTPHeaderField: "User-Agent"
            )
        }
        return req
    }

    private func rewriteM3u8(content: String, baseUrl: URL?, sid: String) -> String {
        let lines = content.components(separatedBy: .newlines)
        let uriPattern = try? NSRegularExpression(pattern: #"URI="([^"]+)""#, options: [])
        var outLines: [String] = []
        outLines.reserveCapacity(lines.count)

        func resolveUri(_ raw: String) -> String? {
            if let baseUrl {
                return URL(string: raw, relativeTo: baseUrl)?.absoluteURL.absoluteString
            }
            return URL(string: raw)?.absoluteString
        }

        for rawLine in lines {
            let line = rawLine.trimmingCharacters(in: CharacterSet(charactersIn: "\r"))
            if line.isEmpty {
                outLines.append("")
                continue
            }
            if line.hasPrefix("#") {
                if line.contains("URI=\""), let regex = uriPattern {
                    let nsLine = line as NSString
                    let matches = regex.matches(in: line, range: NSRange(location: 0, length: nsLine.length))
                    var updated = line
                    for match in matches.reversed() {
                        if match.numberOfRanges >= 2 {
                            let uriRange = match.range(at: 1)
                            let rawUri = nsLine.substring(with: uriRange)
                            if let resolved = resolveUri(rawUri) {
                                let isSubPlaylist = resolved.lowercased().contains(".m3u8")
                                let proxied = buildProxyUrl(targetUrl: resolved, sid: sid, isSegment: !isSubPlaylist && !line.hasPrefix("#EXT-X-KEY"))
                                updated = (updated as NSString).replacingCharacters(in: uriRange, with: proxied)
                            }
                        }
                    }
                    outLines.append(updated)
                } else {
                    outLines.append(line)
                }
            } else {
                if let resolved = resolveUri(line) {
                    let isSubPlaylist = resolved.lowercased().contains(".m3u8")
                    outLines.append(buildProxyUrl(targetUrl: resolved, sid: sid, isSegment: !isSubPlaylist))
                } else {
                    outLines.append(line)
                }
            }
        }
        return outLines.joined(separator: "\n")
    }

    private func unmaskPngPrefix(_ data: Data) -> Data {
        guard data.count > 8 else { return data }
        let bytes = [UInt8](data.prefix(min(data.count, 4096)))
        let isPngHeader = bytes.count >= 4 && bytes[0] == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
        let startsWithTs = bytes[0] == 0x47 && (bytes.count <= 188 || bytes[188] == 0x47)
        if startsWithTs && !isPngHeader {
            return data
        }
        if let syncIndex = findMpegTsSyncOffset(in: data) {
            return data.subdata(in: syncIndex..<data.count)
        }
        return data
    }

    private func findMpegTsSyncOffset(in data: Data) -> Int? {
        let limit = min(data.count, 8192)
        return data.withUnsafeBytes { rawBuf -> Int? in
            guard let ptr = rawBuf.bindMemory(to: UInt8.self).baseAddress else { return nil }
            for i in 0..<limit {
                if ptr[i] == 0x47 {
                    let next1 = i + 188
                    let next2 = i + 376
                    if next1 < data.count && ptr[next1] == 0x47 {
                        if next2 >= data.count || ptr[next2] == 0x47 {
                            return i
                        }
                    }
                }
            }
            return nil
        }
    }

    private func parseByteRange(_ header: String, totalLength: Int) -> ClosedRange<Int>? {
        guard totalLength > 0, header.lowercased().hasPrefix("bytes=") else { return nil }
        let spec = header.dropFirst(6).split(separator: ",").first.map(String.init) ?? ""
        let parts = spec.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 2 else { return nil }
        let startStr = String(parts[0]).trimmingCharacters(in: .whitespaces)
        let endStr = String(parts[1]).trimmingCharacters(in: .whitespaces)
        if startStr.isEmpty, let suffix = Int(endStr), suffix > 0 {
            let start = max(0, totalLength - suffix)
            return start...(totalLength - 1)
        }
        guard let start = Int(startStr), start >= 0, start < totalLength else { return nil }
        let end = Int(endStr).map { min($0, totalLength - 1) } ?? (totalLength - 1)
        guard end >= start else { return nil }
        return start...end
    }

    private func sendSimpleResponse(connection: NWConnection, status: String, body: Data) {
        var headers = "HTTP/1.1 \(status)\r\n"
        headers += "Content-Length: \(body.count)\r\n"
        headers += "Connection: close\r\n\r\n"
        var payload = Data(headers.utf8)
        payload.append(body)
        connection.send(content: payload, completion: .contentProcessed { _ in
            connection.cancel()
        })
    }
}
