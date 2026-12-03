import Foundation
import UIKit
import WebKit
import JkhxShared

final class IosWebViewPlayerSession: NSObject, IosPlayerSessionHandle, WKNavigationDelegate {
    private let container = UIView(frame: .zero)
    private let webView: WKWebView
    private let listener: IosPlayerEventListener
    private var isDestroyed = false

    init(listener: IosPlayerEventListener) {
        self.listener = listener
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        let userContent = WKUserContentController()
        let blockPopupScript = WKUserScript(
            source: "window.open = function() { return null; };",
            injectionTime: .atDocumentStart,
            forMainFrameOnly: false
        )
        userContent.addUserScript(blockPopupScript)
        config.userContentController = userContent

        self.webView = WKWebView(frame: .zero, configuration: config)
        super.init()

        container.backgroundColor = .black
        webView.backgroundColor = .black
        webView.isOpaque = false
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.navigationDelegate = self
        webView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        webView.frame = container.bounds
        container.addSubview(webView)
    }

    deinit {
        destroy()
    }

    func containerView() -> UIView {
        return container
    }

    func load(
        url: String,
        headers: [String: String],
        subtitles: [IosSubtitleItem],
        isEmbed: Bool,
        startPositionMs: Int64
    ) {
        DispatchQueue.main.async { [weak self] in
            guard let self, !self.isDestroyed else { return }
            UIApplication.shared.isIdleTimerDisabled = true
            self.listener.onStateChanged(
                positionMs: 0,
                durationMs: 0,
                isPlaying: true,
                isBuffering: true,
                errorMessage: nil,
                currentSubtitleText: nil
            )

            if isEmbed {
                guard let targetUrl = URL(string: url) else { return }
                var request = URLRequest(url: targetUrl)
                for (k, v) in headers {
                    request.setValue(v, forHTTPHeaderField: k)
                }
                self.webView.load(request)
            } else {
                let proxied = LocalHttpProxyServer.shared.proxify(url: url, headers: headers)
                let escaped = proxied
                    .replacingOccurrences(of: "&", with: "&amp;")
                    .replacingOccurrences(of: "\"", with: "&quot;")
                let html = """
                <!DOCTYPE html>
                <html>
                <head>
                <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
                <style>
                html, body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
                video { width:100%; height:100%; object-fit:contain; background:#000; }
                </style>
                </head>
                <body>
                <video id="v" controls autoplay playsinline webkit-playsinline src="\(escaped)"></video>
                </body>
                </html>
                """
                self.webView.loadHTMLString(html, baseURL: nil)
            }
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard !isDestroyed else { return }
        listener.onStateChanged(
            positionMs: 0,
            durationMs: 0,
            isPlaying: true,
            isBuffering: false,
            errorMessage: nil,
            currentSubtitleText: nil
        )
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        guard !isDestroyed else { return }
        listener.onStateChanged(
            positionMs: 0,
            durationMs: 0,
            isPlaying: false,
            isBuffering: false,
            errorMessage: error.localizedDescription,
            currentSubtitleText: nil
        )
    }

    func play() {
        DispatchQueue.main.async { [weak self] in
            self?.webView.evaluateJavaScript("document.querySelector('video')?.play();", completionHandler: nil)
        }
    }

    func pause() {
        DispatchQueue.main.async { [weak self] in
            self?.webView.evaluateJavaScript("document.querySelector('video')?.pause();", completionHandler: nil)
        }
    }

    func seekTo(positionMs: Int64) {
        let sec = Double(max(0, positionMs)) / 1000.0
        DispatchQueue.main.async { [weak self] in
            self?.webView.evaluateJavaScript("var v=document.querySelector('video');if(v){v.currentTime=\(sec);}", completionHandler: nil)
        }
    }

    func setSpeed(rate: Double) {
        DispatchQueue.main.async { [weak self] in
            self?.webView.evaluateJavaScript("var v=document.querySelector('video');if(v){v.playbackRate=\(rate);}", completionHandler: nil)
        }
    }

    func selectAudioTrack(trackId: Int32) {}
    func selectSubtitleTrack(trackId: Int32) {}
    func setAspectMode(mode: String) {}
    func setSubtitleStyle(
        scale: Double,
        delaySec: Double,
        verticalPos: Int32,
        isBold: Bool,
        textColorHex: String,
        outlineEnabled: Bool,
        outlineColorHex: String
    ) {}
    func setVolume(percent: Double) {}

    func setScreenBrightness(value: Double) {
        let clamped = CGFloat(min(max(value, 0.05), 1.0))
        DispatchQueue.main.async {
            UIScreen.main.brightness = clamped
        }
    }

    func updateNowPlaying(title: String, subtitle: String, artworkUrl: String?) {}
    func addExternalSubtitle(pathOrUrl: String, title: String) {}
    func syncSurfaceSize(widthPt: Double, heightPt: Double) {}

    func destroy() {
        if isDestroyed { return }
        isDestroyed = true
        DispatchQueue.main.async { [weak webView] in
            UIApplication.shared.isIdleTimerDisabled = false
            webView?.stopLoading()
            webView?.navigationDelegate = nil
            webView?.loadHTMLString("", baseURL: nil)
            webView?.removeFromSuperview()
        }
    }
}
