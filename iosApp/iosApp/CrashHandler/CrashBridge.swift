import Foundation

enum CrashBridge {
    private static var isInstalled = false

    static func install(crashLogPath: String) {
        guard !isInstalled else { return }
        isInstalled = true

        let parentDir = (crashLogPath as NSString).deletingLastPathComponent
        if !parentDir.isEmpty {
            try? FileManager.default.createDirectory(
                atPath: parentDir,
                withIntermediateDirectories: true,
                attributes: nil
            )
        }

        crashLogPath.withCString { cPath in
            jkhx_install_signal_handler(cPath)
        }

        NSSetUncaughtExceptionHandler { exception in
            let summary = """
            Name: \(exception.name.rawValue)
            Reason: \(exception.reason ?? "nil")
            CallStack:
            \(exception.callStackSymbols.joined(separator: "\n"))
            """
            summary.withCString { cReason in
                jkhx_write_exception_crash(cReason)
            }
        }
    }
}
