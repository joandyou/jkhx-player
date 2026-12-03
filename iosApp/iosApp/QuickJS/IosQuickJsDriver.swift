import Foundation
import JkhxShared

private final class BridgeHandlerBox {
    let callback: Plugin_runtimeNativeBridgeCallback

    init(callback: Plugin_runtimeNativeBridgeCallback) {
        self.callback = callback
    }
}

private func jkhxCDispatchCallback(
    actionPtr: UnsafePointer<CChar>?,
    payloadPtr: UnsafePointer<CChar>?,
    userData: UnsafeMutableRawPointer?
) -> UnsafeMutablePointer<CChar>? {
    guard let userData else {
        return strdup("null")
    }
    let box = Unmanaged<BridgeHandlerBox>.fromOpaque(userData).takeUnretainedValue()
    let action = actionPtr.map { String(cString: $0) } ?? ""
    let payload = payloadPtr.map { String(cString: $0) } ?? ""
    let result = box.callback.onNativeCall(action: action, payloadJson: payload)
    return strdup(result)
}

final class IosQuickJsDriverImpl: NSObject, Plugin_runtimeIosQuickJsDriver {
    static let shared = IosQuickJsDriverImpl()

    private let lock = NSLock()
    private var handlerBoxes: [Int64: BridgeHandlerBox] = [:]
    private var contextToRuntime: [Int64: Int64] = [:]

    private override init() {
        super.init()
    }

    func createRuntime(memLimit: Int64, stackSize: Int64) -> Int64 {
        return jkhx_qjs_create_runtime(memLimit, stackSize)
    }

    func destroyRuntime(rtPtr: Int64) {
        lock.lock()
        let orphanedContexts = contextToRuntime.filter { $0.value == rtPtr }.map { $0.key }
        for ctx in orphanedContexts {
            handlerBoxes.removeValue(forKey: ctx)
            contextToRuntime.removeValue(forKey: ctx)
        }
        lock.unlock()
        jkhx_qjs_destroy_runtime(rtPtr)
    }

    func createContext(rtPtr: Int64) -> Int64 {
        let ctxPtr = jkhx_qjs_create_context(rtPtr)
        if ctxPtr != 0 {
            lock.lock()
            contextToRuntime[ctxPtr] = rtPtr
            lock.unlock()
        }
        return ctxPtr
    }

    func destroyContext(ctxPtr: Int64) {
        lock.lock()
        handlerBoxes.removeValue(forKey: ctxPtr)
        contextToRuntime.removeValue(forKey: ctxPtr)
        lock.unlock()
        jkhx_qjs_destroy_context(ctxPtr)
    }

    func setTimeout(rtPtr: Int64, timeoutMs: Int64) {
        jkhx_qjs_set_timeout(rtPtr, timeoutMs)
    }

    func eval(ctxPtr: Int64, script: String, filename: String) -> String? {
        var errorPtr: UnsafeMutablePointer<CChar>? = nil
        let resultPtr = script.withCString { cScript in
            filename.withCString { cFilename in
                jkhx_qjs_eval(ctxPtr, cScript, cFilename, &errorPtr)
            }
        }

        if let errorPtr {
            let errMessage = String(cString: errorPtr)
            jkhx_qjs_free_string(errorPtr)
            if let resultPtr {
                jkhx_qjs_free_string(resultPtr)
            }
            return "__JKHX_QJS_ERR__:" + errMessage
        }

        guard let resultPtr else {
            return nil
        }
        let result = String(cString: resultPtr)
        jkhx_qjs_free_string(resultPtr)
        return result
    }

    func registerBridge(ctxPtr: Int64, bridgeHandler: Plugin_runtimeNativeBridgeCallback) {
        let box = BridgeHandlerBox(callback: bridgeHandler)
        lock.lock()
        handlerBoxes[ctxPtr] = box
        lock.unlock()
        let opaque = Unmanaged.passUnretained(box).toOpaque()
        jkhx_qjs_register_bridge(ctxPtr, jkhxCDispatchCallback, opaque)
    }
}
