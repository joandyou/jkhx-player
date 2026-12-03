import Foundation
import SwiftUI
import JkhxShared

@main
struct iOSApp: App {
    init() {
        let cachesUrl = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        let crashPath = cachesUrl
            .appendingPathComponent("jkhx_logs", isDirectory: true)
            .appendingPathComponent("last_crash.log", isDirectory: false)
            .path

        CrashBridge.install(crashLogPath: crashPath)

        MainViewControllerKt.logFromSwift(
            level: "INFO",
            tag: "App",
            message: "iOSApp initialized; crash handler registered at \(crashPath)"
        )
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .preferredColorScheme(.dark)
        }
    }
}
