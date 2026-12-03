import Foundation
import UIKit
import WebKit
import JkhxShared

private final class WeakScriptMessageHandler: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?

    init(target: WKScriptMessageHandler) {
        self.target = target
        super.init()
    }

    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage
    ) {
        target?.userContentController(userContentController, didReceive: message)
    }
}

final class IosHeadlessWebViewSniffer: NSObject, Plugin_runtimePlatformWebviewSniffer {
    static let shared = IosHeadlessWebViewSniffer()

    private static let adBlockRulesJson = """
    [
      {"trigger":{"url-filter":".*(doubleclick\\.net|google-analytics\\.com|googlesyndication\\.com|adservice\\.google|popads\\.net|popcash\\.net|propellerads|exoclick).*"},"action":{"type":"block"}}
    ]
    """

    private var cachedRuleList: WKContentRuleList?

    private override init() {
        super.init()
    }

    func sniff(
        url: String,
        injectJs: String,
        timeoutMs: Int64,
        headers: [String: String],
        completionHandler: @escaping (String?, Error?) -> Void
    ) {
        DispatchQueue.main.async {
            if let cached = self.cachedRuleList {
                self.startSniffSession(
                    url: url,
                    injectJs: injectJs,
                    timeoutMs: timeoutMs,
                    headers: headers,
                    ruleList: cached,
                    completionHandler: completionHandler
                )
            } else {
                WKContentRuleListStore.default().compileContentRuleList(
                    forIdentifier: "jkhx_sniffer_adblock",
                    encodedContentRuleList: Self.adBlockRulesJson
                ) { ruleList, _ in
                    DispatchQueue.main.async {
                        if let ruleList {
                            self.cachedRuleList = ruleList
                        }
                        self.startSniffSession(
                            url: url,
                            injectJs: injectJs,
                            timeoutMs: timeoutMs,
                            headers: headers,
                            ruleList: ruleList,
                            completionHandler: completionHandler
                        )
                    }
                }
            }
        }
    }

    private func startSniffSession(
        url: String,
        injectJs: String,
        timeoutMs: Int64,
        headers: [String: String],
        ruleList: WKContentRuleList?,
        completionHandler: @escaping (String?, Error?) -> Void
    ) {
        let session = SniffSession(
            urlString: url,
            injectJs: injectJs,
            timeoutMs: timeoutMs,
            headers: headers,
            ruleList: ruleList,
            completion: completionHandler
        )
        session.start()
    }
}

private final class SniffSession: NSObject, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate {
    private let urlString: String
    private let injectJs: String
    private let timeoutMs: Int64
    private let headers: [String: String]
    private let ruleList: WKContentRuleList?
    private var completion: ((String?, Error?) -> Void)?

    private var webView: WKWebView?
    private var timeoutWorkItem: DispatchWorkItem?
    private var isFinished = false
    private var selfRetain: SniffSession?

    init(
        urlString: String,
        injectJs: String,
        timeoutMs: Int64,
        headers: [String: String],
        ruleList: WKContentRuleList?,
        completion: @escaping (String?, Error?) -> Void
    ) {
        self.urlString = urlString
        self.injectJs = injectJs
        self.timeoutMs = max(1000, timeoutMs)
        self.headers = headers
        self.ruleList = ruleList
        self.completion = completion
        super.init()
    }

    func start() {
        selfRetain = self

        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = WKWebsiteDataStore.default()

        let userContentController = WKUserContentController()
        if let ruleList {
            userContentController.add(ruleList)
        }

        let shimJs = """
        (function() {
            try { window.open = function() { return null; }; } catch(e) {}
            window.__sniffer_bridge = {
                postMessage: function(msg) {
                    try {
                        window.webkit.messageHandlers.__sniffer_bridge.postMessage(String(msg));
                    } catch(e) {}
                }
            };
        })();
        """
        userContentController.addUserScript(
            WKUserScript(source: shimJs, injectionTime: .atDocumentStart, forMainFrameOnly: false)
        )

        if !injectJs.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            userContentController.addUserScript(
                WKUserScript(source: injectJs, injectionTime: .atDocumentStart, forMainFrameOnly: false)
            )
        }

        userContentController.add(WeakScriptMessageHandler(target: self), name: "__sniffer_bridge")
        config.userContentController = userContentController

        // Attach 1x1 alpha=0.01 WKWebView to active UIWindow so WebKit does NOT throttle JS
        let wv = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: config)
        wv.alpha = 0.01
        wv.isUserInteractionEnabled = false
        wv.navigationDelegate = self
        wv.uiDelegate = self
        wv.customUserAgent = headers["User-Agent"]
            ?? "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

        if let hostWindow = Self.findActiveWindow() {
            hostWindow.addSubview(wv)
        }
        self.webView = wv

        let workItem = DispatchWorkItem { [weak self] in
            self?.finish(result: nil)
        }
        timeoutWorkItem = workItem
        DispatchQueue.main.asyncAfter(
            deadline: .now() + .milliseconds(Int(timeoutMs)),
            execute: workItem
        )

        guard let targetUrl = URL(string: urlString) else {
            finish(result: nil)
            return
        }

        var request = URLRequest(url: targetUrl)
        for (k, v) in headers {
            if k.caseInsensitiveCompare("User-Agent") != .orderedSame {
                request.setValue(v, forHTTPHeaderField: k)
            }
        }
        wv.load(request)
    }

    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage
    ) {
        guard !isFinished, message.name == "__sniffer_bridge" else { return }
        let rawResult = String(describing: message.body)

        guard let targetUrl = URL(string: urlString),
              let cookieStore = webView?.configuration.websiteDataStore.httpCookieStore else {
            finish(result: rawResult)
            return
        }

        cookieStore.getAllCookies { [weak self] cookies in
            guard let self else { return }
            let host = targetUrl.host?.lowercased() ?? ""
            let matching = cookies.filter { cookie in
                let domain = cookie.domain.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
                return host.isEmpty || host == domain || host.hasSuffix("." + domain)
            }
            let cookieHeader = matching.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")

            var finalJson = rawResult
            if !cookieHeader.isEmpty,
               let data = rawResult.data(using: .utf8),
               var dict = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
               dict["cookies"] == nil {
                dict["cookies"] = cookieHeader
                if let mergedData = try? JSONSerialization.data(withJSONObject: dict),
                   let mergedString = String(data: mergedData, encoding: .utf8) {
                    finalJson = mergedString
                }
            }
            DispatchQueue.main.async {
                self.finish(result: finalJson)
            }
        }
    }

    func webView(
        _ webView: WKWebView,
        createWebViewWith configuration: WKWebViewConfiguration,
        for navigationAction: WKNavigationAction,
        windowFeatures: WKWindowFeatures
    ) -> WKWebView? {
        return nil
    }

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
        let scheme = navigationAction.request.url?.scheme?.lowercased() ?? ""
        if scheme == "http" || scheme == "https" || scheme == "about" || scheme == "data" || scheme == "blob" {
            decisionHandler(.allow)
        } else {
            decisionHandler(.cancel)
        }
    }

    private func finish(result: String?) {
        guard !isFinished else { return }
        isFinished = true

        timeoutWorkItem?.cancel()
        timeoutWorkItem = nil

        if let wv = webView {
            wv.configuration.userContentController.removeScriptMessageHandler(forName: "__sniffer_bridge")
            wv.configuration.userContentController.removeAllUserScripts()
            wv.stopLoading()
            wv.navigationDelegate = nil
            wv.uiDelegate = nil
            wv.removeFromSuperview()
        }
        webView = nil

        let cb = completion
        completion = nil
        cb?(result, nil)

        selfRetain = nil
    }

    private static func findActiveWindow() -> UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        for scene in scenes where scene.activationState == .foregroundActive {
            if let keyWin = scene.windows.first(where: { $0.isKeyWindow }) {
                return keyWin
            }
            if let firstWin = scene.windows.first {
                return firstWin
            }
        }
        return scenes.first?.windows.first
    }
}
