import Foundation
import SwiftUI
import UIKit
import JkhxShared

final class OrientationLockCoordinator {
    static let shared = OrientationLockCoordinator()
    private(set) var supportedOrientations: UIInterfaceOrientationMask = .allButUpsideDown

    private init() {}

    func apply(lockName: String) {
        let mask: UIInterfaceOrientationMask
        switch lockName.uppercased() {
        case "PORTRAIT":
            mask = .portrait
        case "LANDSCAPE":
            mask = .landscape
        default:
            mask = .allButUpsideDown
        }
        DispatchQueue.main.async {
            self.supportedOrientations = mask
            guard let windowScene = UIApplication.shared.connectedScenes
                .compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }) ??
                UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first
            else {
                return
            }
            if #available(iOS 16.0, *) {
                windowScene.windows.first(where: { $0.isKeyWindow })?
                    .rootViewController?
                    .setNeedsUpdateOfSupportedInterfaceOrientations()
                windowScene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
            }
        }
    }
}

final class JkhxAppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        return OrientationLockCoordinator.shared.supportedOrientations
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(JkhxAppDelegate.self) var appDelegate

    init() {
        let docsUrl = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        let crashPath = docsUrl
            .appendingPathComponent("jkhx_logs", isDirectory: true)
            .appendingPathComponent("last_crash.log", isDirectory: false)
            .path

        CrashBridge.install(crashLogPath: crashPath)
        LocalHttpProxyServer.shared.start()
        IosPluginBridgesKt.registerIosPluginDrivers(
            quickJsDriver: IosQuickJsDriverImpl.shared,
            snifferDriver: IosHeadlessWebViewSniffer.shared
        )
        IosPluginBridgesKt.registerIosPlayerAndProxyDrivers(
            playerDriver: IosPlayerDriverImpl.shared,
            proxyDriver: LocalHttpProxyServer.shared
        )
        IosPluginBridgesKt.registerIosTtsDriver(driver: IosTtsEngine.shared)
        IosPluginBridgesKt.registerIosGoogleAuthDriver(driver: IosGoogleAuthDriverImpl.shared)
        IosPluginBridgesKt.registerIosOrientationHandler { lockName in
            OrientationLockCoordinator.shared.apply(lockName: lockName)
        }

        MainViewControllerKt.logFromSwift(
            level: "INFO",
            tag: "App",
            message: "iOSApp initialized; crash handler, LocalProxy, QuickJS/Sniffer, MPV & orientation bridges registered"
        )
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .preferredColorScheme(.dark)
        }
    }
}
