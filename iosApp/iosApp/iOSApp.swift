import SwiftUI
import JkhxShared

@main
struct iOSApp: App {
    init() {
        let crashPath = MainViewControllerKt.crashLogFilePath()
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
