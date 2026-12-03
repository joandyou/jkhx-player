import Foundation
import SwiftUI
import JkhxShared

@main
struct iOSApp: App {
    init() {
        let docsUrl = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        let crashPath = docsUrl
            .appendingPathComponent("jkhx_logs", isDirectory: true)
            .appendingPathComponent("last_crash.log", isDirectory: false)
            .path

        CrashBridge.install(crashLogPath: crashPath)
        Plugin_runtimeIosQuickJsRegistry.shared.driver = IosQuickJsDriverImpl.shared
        Plugin_runtimeIosQuickJsRegistry.shared.webviewSniffer = IosHeadlessWebViewSniffer.shared

        MainViewControllerKt.logFromSwift(
            level: "INFO",
            tag: "App",
            message: "iOSApp initialized; crash handler & QuickJS/Sniffer bridges registered"
        )
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .preferredColorScheme(.dark)
        }
    }
}
