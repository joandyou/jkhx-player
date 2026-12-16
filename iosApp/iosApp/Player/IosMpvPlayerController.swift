import Foundation
import Darwin
import UIKit
import AVFoundation
import Metal
import Libmpv
import JkhxShared

final class MpvMetalLayer: CAMetalLayer {
    var preferredDrawableSize: CGSize?

    private func commitOffMainThread(_ change: () -> Void) {
        if Thread.isMainThread {
            change()
            return
        }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        change()
        CATransaction.commit()
    }

    override var drawableSize: CGSize {
        get { return super.drawableSize }
        set {
            guard Int(newValue.width) > 1 && Int(newValue.height) > 1 else { return }
            if let preferred = preferredDrawableSize,
               newValue.width < preferred.width || newValue.height < preferred.height {
                commitOffMainThread { super.drawableSize = preferred }
                return
            }
            commitOffMainThread { super.drawableSize = newValue }
        }
    }
}

final class MpvMetalContainerView: UIView {
    override class var layerClass: AnyClass { MpvMetalLayer.self }
    var metalLayer: MpvMetalLayer { layer as! MpvMetalLayer }

    private var lastDrawableSize: CGSize = .zero
    private var explicitSize: CGSize? = nil
    private var pendingLayoutWorkItems: [DispatchWorkItem] = []
    var onDrawableSizeChanged: (() -> Void)?

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        clipsToBounds = true
        autoresizingMask = [.flexibleWidth, .flexibleHeight]
        metalLayer.framebufferOnly = true
        metalLayer.backgroundColor = UIColor.black.cgColor
        metalLayer.pixelFormat = .bgra8Unorm
        metalLayer.contentsGravity = .resize
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        syncMetalLayer()
        scheduleDeferredSync()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let changed = syncMetalLayer()
        if changed {
            scheduleDeferredSync()
        }
    }

    func syncToSize(_ size: CGSize) {
        guard size.width > 1, size.height > 1 else { return }
        explicitSize = size
        let targetBounds = CGRect(origin: .zero, size: size)
        if bounds != targetBounds {
            bounds = targetBounds
        }
        var targetFrame = frame
        if targetFrame.size != size {
            targetFrame.size = size
            frame = targetFrame
        }
        _ = syncMetalLayer()
        scheduleDeferredSync()
    }

    func cancelPendingLayout() {
        pendingLayoutWorkItems.forEach { $0.cancel() }
        pendingLayoutWorkItems.removeAll()
    }

    private func scheduleDeferredSync() {
        cancelPendingLayout()
        for delay in [0.05, 0.15, 0.35] {
            let item = DispatchWorkItem { [weak self] in
                _ = self?.syncMetalLayer()
            }
            pendingLayoutWorkItems.append(item)
            DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: item)
        }
    }

    @discardableResult
    private func syncMetalLayer() -> Bool {
        let targetSize: CGSize
        if let exp = explicitSize, exp.width > 1, exp.height > 1 {
            targetSize = exp
        } else {
            targetSize = bounds.size
        }
        guard targetSize.width > 1, targetSize.height > 1 else { return false }
        let screen = window?.screen ?? UIScreen.main
        let scale = max(screen.scale, screen.nativeScale)
        let newDrawableSize = CGSize(
            width: (targetSize.width * scale).rounded(.toNearestOrAwayFromZero),
            height: (targetSize.height * scale).rounded(.toNearestOrAwayFromZero)
        )
        let targetRect = CGRect(origin: .zero, size: targetSize)
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        metalLayer.contentsScale = scale
        metalLayer.preferredDrawableSize = newDrawableSize
        let changed = newDrawableSize != lastDrawableSize || metalLayer.drawableSize != newDrawableSize
        if changed {
            metalLayer.drawableSize = newDrawableSize
            lastDrawableSize = newDrawableSize
        }
        CATransaction.commit()
        if changed {
            onDrawableSizeChanged?()
        }
        return changed
    }
}

final class IosMpvPlayerSession: NSObject, IosPlayerSessionHandle {
    private let view = MpvMetalContainerView(frame: .zero)
    private let listener: IosPlayerEventListener
    private let eventQueue = DispatchQueue(label: "com.jkhx.mpv.events", qos: .userInitiated)
    private let commandQueue = DispatchQueue(label: "com.jkhx.mpv.commands", qos: .userInitiated)
    private let stateLock = NSLock()

    private var mpv: OpaquePointer?
    private var isDestroyed = false

    private var currentPositionMs: Int64 = 0
    private var currentDurationMs: Int64 = 0
    private var isPaused: Bool = false
    private var isBuffering: Bool = true
    private var lastError: String? = nil
    private var currentSubtitleText: String? = nil
    private var cacheSpeedBytesPerSec: Int64 = 0
    private var bufferedBytes: Int64 = 0
    private var bufferPercent: Int32 = 0
    private var lastBufferNotifyTime: TimeInterval = 0
    private var streamStartRxBytes: UInt64 = 0
    private var lastSampleRxBytes: UInt64 = 0
    private var lastSampleRxTime: TimeInterval = 0
    private var lastPollStatsTime: TimeInterval = 0

    private var aspectMode: String = "fit"
    private var volumePercent: Double = 100.0
    private var subScale: Double = 1.0
    private var subDelaySec: Double = 0.0
    private var subPos: Int64 = 95
    private var subBold: Bool = false
    private var subColorHex: String = "#FFFFFFFF"
    private var subOutlineEnabled: Bool = true
    private var subOutlineColorHex: String = "#FF000000"
    private var currentSpeed: Double = 1.0
    private var pendingStartPositionMs: Int64 = 0
    private var nowPlaying: IosNowPlayingController?

    private var lastLoadedUrl: String? = nil
    private var lastLoadedHeaders: [String: String] = [:]
    private var lastLoadedSubtitles: [IosSubtitleItem] = []
    private var lastLoadedIsEmbed: Bool = false
    private var isInBackground: Bool = false
    private var wasPlayingBeforeBackground: Bool = false
    private var backgroundResumePosMs: Int64 = 0
    private var needsReloadOnForeground: Bool = false
    private var lifecycleObservers: [NSObjectProtocol] = []

    init(listener: IosPlayerEventListener) {
        self.listener = listener
        super.init()
        self.nowPlaying = IosNowPlayingController(
            onPlay: { [weak self] in self?.play() },
            onPause: { [weak self] in self?.pause() },
            onSeekToMs: { [weak self] ms in self?.seekTo(positionMs: ms) },
            onSeekByMs: { [weak self] delta in
                guard let self else { return }
                self.seekTo(positionMs: max(0, self.currentPositionMs + delta))
            }
        )
        configureAudioSession()
        setupMpv()
        setupLifecycleObservers()
        view.onDrawableSizeChanged = { [weak self] in
            self?.commandQueue.async { [weak self] in
                guard let self = self, !self.isDestroyed, let handle = self.mpv else { return }
                self.forceViewportRefresh(handle)
            }
            self?.commandQueue.asyncAfter(deadline: .now() + 0.25) { [weak self] in
                guard let self = self, !self.isDestroyed, let handle = self.mpv else { return }
                self.forceViewportRefresh(handle)
            }
        }
    }

    deinit {
        destroy()
    }

    func syncSurfaceSize(widthPt: Double, heightPt: Double) {
        DispatchQueue.main.async { [weak self] in
            self?.view.syncToSize(CGSize(width: widthPt, height: heightPt))
        }
    }

    func containerView() -> UIView {
        return view
    }

    private func setupLifecycleObservers() {
        let nc = NotificationCenter.default
        let resignObs = nc.addObserver(
            forName: UIApplication.willResignActiveNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleEnterBackground()
        }
        let bgObs = nc.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleEnterBackground()
        }
        let fgObs = nc.addObserver(
            forName: UIApplication.willEnterForegroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleReturnToForeground()
        }
        let activeObs = nc.addObserver(
            forName: UIApplication.didBecomeActiveNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleReturnToForeground()
        }
        lifecycleObservers = [resignObs, bgObs, fgObs, activeObs]
    }

    private func handleEnterBackground() {
        commandQueue.async { [weak self] in
            guard let self else { return }
            self.stateLock.lock()
            let destroyed = self.isDestroyed
            let alreadyBg = self.isInBackground
            let handle = self.mpv
            if !destroyed && !alreadyBg {
                self.isInBackground = true
            }
            self.stateLock.unlock()
            guard !destroyed && !alreadyBg else { return }

            self.wasPlayingBeforeBackground = !self.isPaused
            self.backgroundResumePosMs = self.currentPositionMs

            if let handle {
                var pauseFlag: Int32 = 1
                mpv_set_property(handle, "pause", MPV_FORMAT_FLAG, &pauseFlag)
                mpv_set_property_string(handle, "vid", "no")
                self.isPaused = true
                self.notifyState()
            }
        }
    }

    private func handleReturnToForeground() {
        commandQueue.async { [weak self] in
            guard let self else { return }
            self.stateLock.lock()
            let destroyed = self.isDestroyed
            let wasBg = self.isInBackground
            let handle = self.mpv
            if !destroyed && wasBg {
                self.isInBackground = false
            }
            self.stateLock.unlock()
            guard !destroyed && wasBg else { return }

            LocalHttpProxyServer.shared.ensureRunning()
            self.configureAudioSession()

            guard let handle else { return }
            mpv_set_property_string(handle, "vid", "auto")

            var eofFlag: Int32 = 0
            mpv_get_property(handle, "eof-reached", MPV_FORMAT_FLAG, &eofFlag)
            let shouldReload = self.needsReloadOnForeground || self.lastError != nil || eofFlag != 0

            if shouldReload, let url = self.lastLoadedUrl {
                self.needsReloadOnForeground = false
                self.lastError = nil
                self.isBuffering = true
                self.notifyState()
                self.loadInternal(
                    handle: handle,
                    url: url,
                    headers: self.lastLoadedHeaders,
                    subtitles: self.lastLoadedSubtitles,
                    isEmbed: self.lastLoadedIsEmbed,
                    startPositionMs: self.backgroundResumePosMs
                )
                if !self.wasPlayingBeforeBackground {
                    var pauseFlag: Int32 = 1
                    mpv_set_property(handle, "pause", MPV_FORMAT_FLAG, &pauseFlag)
                } else {
                    var pauseFlag: Int32 = 0
                    mpv_set_property(handle, "pause", MPV_FORMAT_FLAG, &pauseFlag)
                }
            } else {
                self.forceViewportRefresh(handle)
                if self.wasPlayingBeforeBackground {
                    var pauseFlag: Int32 = 0
                    mpv_set_property(handle, "pause", MPV_FORMAT_FLAG, &pauseFlag)
                }
                self.commandQueue.asyncAfter(deadline: .now() + 0.25) { [weak self] in
                    guard let self, !self.isDestroyed, let h = self.mpv else { return }
                    self.forceViewportRefresh(h)
                }
            }
        }
    }

    private func configureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try session.setActive(true)
        } catch {
            MainViewControllerKt.logFromSwift(
                level: "WARN",
                tag: "MPV",
                message: "AVAudioSession error: \(error.localizedDescription)"
            )
        }
    }

    private func setupMpv() {
        guard let handle = mpv_create() else {
            lastError = "mpv_create failed"
            notifyState()
            return
        }
        mpv = handle

        var layerPtr = Int64(Int(bitPattern: Unmanaged.passUnretained(view.metalLayer).toOpaque()))
        mpv_set_option(handle, "wid", MPV_FORMAT_INT64, &layerPtr)
        mpv_set_option_string(handle, "vo", "gpu-next")
        mpv_set_option_string(handle, "gpu-api", "vulkan")
        mpv_set_option_string(handle, "gpu-context", "moltenvk")
        mpv_set_option_string(handle, "vulkan-swap-mode", "fifo")
        mpv_set_option_string(handle, "vulkan-queue-count", "1")
        mpv_set_option_string(handle, "video-rotate", "no")
        mpv_set_option_string(handle, "hwdec", "videotoolbox")
        mpv_set_option_string(handle, "hwdec-software-fallback", "300")
        mpv_set_option_string(handle, "ao", "audiounit")
        mpv_set_option_string(handle, "audio-fallback-to-null", "yes")
        mpv_set_option_string(handle, "volume-max", "200")
        mpv_set_option_string(handle, "cache", "yes")
        mpv_set_option_string(handle, "demuxer-max-bytes", "64MiB")
        mpv_set_option_string(handle, "network-timeout", "180")
        mpv_set_option_string(handle, "demuxer-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=10")
        mpv_set_option_string(handle, "keep-open", "yes")
        mpv_set_option_string(handle, "sub-auto", "fuzzy")
        mpv_set_option_string(handle, "ytdl", "no")

        mpv_observe_property(handle, 1, "time-pos", MPV_FORMAT_DOUBLE)
        mpv_observe_property(handle, 2, "duration", MPV_FORMAT_DOUBLE)
        mpv_observe_property(handle, 3, "pause", MPV_FORMAT_FLAG)
        mpv_observe_property(handle, 4, "paused-for-cache", MPV_FORMAT_FLAG)
        mpv_observe_property(handle, 5, "track-list/count", MPV_FORMAT_INT64)
        mpv_observe_property(handle, 6, "sub-text", MPV_FORMAT_STRING)
        mpv_observe_property(handle, 7, "cache-speed", MPV_FORMAT_INT64)
        mpv_observe_property(handle, 8, "cache-buffering-state", MPV_FORMAT_INT64)
        mpv_observe_property(handle, 9, "demuxer-cache-state/fw-bytes", MPV_FORMAT_INT64)

        let initErr = mpv_initialize(handle)
        if initErr < 0 {
            lastError = String(cString: mpv_error_string(initErr))
            mpv_terminate_destroy(handle)
            mpv = nil
            notifyState()
            return
        }

        MainViewControllerKt.logFromSwift(
            level: "INFO",
            tag: "MPV",
            message: "Initialized libmpv (vo=gpu-next, gpu-context=moltenvk, hwdec=videotoolbox)"
        )
        startEventLoop()
    }

    private func startEventLoop() {
        eventQueue.async { [weak self] in
            var activeHandle: OpaquePointer? = nil
            while true {
                guard let self else { break }
                self.stateLock.lock()
                let destroyed = self.isDestroyed
                let maybeHandle = self.mpv
                self.stateLock.unlock()

                if let h = maybeHandle { activeHandle = h }
                guard !destroyed, let handle = maybeHandle else { break }

                guard let eventPtr = mpv_wait_event(handle, 0.25) else {
                    self.pollBufferStatsIfNeeded(handle: handle)
                    continue
                }
                let event = eventPtr.pointee

                switch event.event_id {
                case MPV_EVENT_SHUTDOWN:
                    self.stateLock.lock()
                    self.isDestroyed = true
                    self.mpv = nil
                    self.stateLock.unlock()
                    if let h = activeHandle {
                        mpv_terminate_destroy(h)
                        activeHandle = nil
                    }
                    return
                case MPV_EVENT_START_FILE:
                    self.isBuffering = true
                    self.lastError = nil
                    self.cacheSpeedBytesPerSec = 0
                    self.bufferedBytes = 0
                    self.bufferPercent = 0
                    let rx = self.readDeviceRxBytes()
                    self.streamStartRxBytes = rx
                    self.lastSampleRxBytes = rx
                    self.lastSampleRxTime = Date().timeIntervalSince1970
                    self.lastPollStatsTime = 0
                    self.notifyBufferStats(force: true)
                    self.notifyState()
                case MPV_EVENT_FILE_LOADED, MPV_EVENT_PLAYBACK_RESTART:
                    self.isBuffering = false
                    if event.event_id == MPV_EVENT_FILE_LOADED, let h = activeHandle {
                        self.applyPersistedOptions(h)
                        let targetMs = self.pendingStartPositionMs
                        self.pendingStartPositionMs = 0
                        if targetMs > 1000 && self.currentPositionMs < 1500 {
                            self.commandQueue.async { [weak self] in
                                guard let self, !self.isDestroyed, let handle = self.mpv else { return }
                                let secStr = String(format: "%.3f", Double(targetMs) / 1000.0)
                                self.sendCommand(handle, ["seek", secStr, "absolute"])
                            }
                        }
                    }
                    self.refreshTracks()
                    self.notifyState(forceNowPlaying: true)
                case MPV_EVENT_END_FILE:
                    if let rawData = event.data {
                        let endData = UnsafePointer<mpv_event_end_file>(OpaquePointer(rawData)).pointee
                        if endData.reason == MPV_END_FILE_REASON_ERROR {
                            self.stateLock.lock()
                            let inBg = self.isInBackground
                            self.stateLock.unlock()
                            if inBg {
                                self.needsReloadOnForeground = true
                                self.isBuffering = false
                            } else {
                                self.lastError = String(cString: mpv_error_string(endData.error))
                                self.isBuffering = false
                                self.notifyState()
                            }
                        }
                    }
                case MPV_EVENT_PROPERTY_CHANGE:
                    if let rawData = event.data {
                        let prop = UnsafePointer<mpv_event_property>(OpaquePointer(rawData)).pointee
                        if let namePtr = prop.name {
                            let name = String(cString: namePtr)
                            self.handlePropertyChange(name: name, prop: prop)
                        }
                    }
                default:
                    break
                }
                self.pollBufferStatsIfNeeded(handle: handle)
            }
            if let h = activeHandle {
                mpv_terminate_destroy(h)
                MainViewControllerKt.logFromSwift(
                    level: "INFO",
                    tag: "MPV",
                    message: "libmpv destroyed cleanly"
                )
            }
        }
    }

    private func handlePropertyChange(name: String, prop: mpv_event_property) {
        switch name {
        case "time-pos":
            if prop.format == MPV_FORMAT_DOUBLE, let ptr = prop.data?.assumingMemoryBound(to: Double.self) {
                currentPositionMs = Int64(max(0, ptr.pointee * 1000.0))
                notifyState()
            }
        case "duration":
            if prop.format == MPV_FORMAT_DOUBLE, let ptr = prop.data?.assumingMemoryBound(to: Double.self) {
                currentDurationMs = Int64(max(0, ptr.pointee * 1000.0))
                notifyState()
            }
        case "pause":
            if prop.format == MPV_FORMAT_FLAG, let ptr = prop.data?.assumingMemoryBound(to: Int32.self) {
                isPaused = ptr.pointee != 0
                notifyState(forceNowPlaying: true)
            }
        case "paused-for-cache":
            if prop.format == MPV_FORMAT_FLAG, let ptr = prop.data?.assumingMemoryBound(to: Int32.self) {
                isBuffering = ptr.pointee != 0
                notifyState()
            }
        case "track-list/count":
            refreshTracks()
        case "sub-text":
            if prop.format == MPV_FORMAT_STRING,
               let cStrPtr = prop.data?.assumingMemoryBound(to: UnsafePointer<CChar>?.self).pointee {
                let text = String(cString: cStrPtr).trimmingCharacters(in: .whitespacesAndNewlines)
                currentSubtitleText = text.isEmpty ? nil : text
            } else {
                currentSubtitleText = nil
            }
            notifyState()
        case "cache-speed":
            if prop.format == MPV_FORMAT_INT64, let ptr = prop.data?.assumingMemoryBound(to: Int64.self) {
                cacheSpeedBytesPerSec = max(0, ptr.pointee)
                notifyBufferStats()
            }
        case "cache-buffering-state":
            if prop.format == MPV_FORMAT_INT64, let ptr = prop.data?.assumingMemoryBound(to: Int64.self) {
                bufferPercent = Int32(max(0, min(100, ptr.pointee)))
                notifyBufferStats()
            }
        case "demuxer-cache-state/fw-bytes":
            if prop.format == MPV_FORMAT_INT64, let ptr = prop.data?.assumingMemoryBound(to: Int64.self) {
                bufferedBytes = max(0, ptr.pointee)
                notifyBufferStats()
            }
        default:
            break
        }
    }

    private func readDeviceRxBytes() -> UInt64 {
        var ifaddr: UnsafeMutablePointer<ifaddrs>? = nil
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else { return 0 }
        defer { freeifaddrs(ifaddr) }
        var total: UInt64 = 0
        var ptr: UnsafeMutablePointer<ifaddrs>? = firstAddr
        while let current = ptr {
            let iface = current.pointee
            if let addr = iface.ifa_addr, addr.pointee.sa_family == UInt8(AF_LINK),
               let namePtr = iface.ifa_name,
               let dataPtr = iface.ifa_data {
                let name = String(cString: namePtr)
                if name.hasPrefix("en") || name.hasPrefix("pdp_ip") {
                    let data = dataPtr.assumingMemoryBound(to: if_data.self).pointee
                    total &+= UInt64(data.ifi_ibytes)
                }
            }
            ptr = iface.ifa_next
        }
        return total
    }

    private func pollBufferStatsIfNeeded(handle: OpaquePointer) {
        guard isBuffering || !isPaused else { return }
        let now = Date().timeIntervalSince1970
        let minInterval = isBuffering ? 0.45 : 1.0
        guard (now - lastPollStatsTime) >= minInterval else { return }
        lastPollStatsTime = now

        var mpvSpeed: Int64 = 0
        mpv_get_property(handle, "cache-speed", MPV_FORMAT_INT64, &mpvSpeed)
        var mpvFwBytes: Int64 = 0
        mpv_get_property(handle, "demuxer-cache-state/fw-bytes", MPV_FORMAT_INT64, &mpvFwBytes)
        var mpvBufPct: Int64 = 0
        mpv_get_property(handle, "cache-buffering-state", MPV_FORMAT_INT64, &mpvBufPct)

        let curRx = readDeviceRxBytes()
        if lastSampleRxTime <= 0 {
            streamStartRxBytes = curRx
            lastSampleRxBytes = curRx
            lastSampleRxTime = now
        }
        let dt = max(0.1, now - lastSampleRxTime)
        let deltaRx = curRx >= lastSampleRxBytes ? (curRx - lastSampleRxBytes) : 0
        let osSpeed = Int64(Double(deltaRx) / dt)
        let osDownloaded = curRx >= streamStartRxBytes ? Int64(curRx - streamStartRxBytes) : 0
        lastSampleRxBytes = curRx
        lastSampleRxTime = now

        cacheSpeedBytesPerSec = mpvSpeed > 0 ? mpvSpeed : max(0, osSpeed)
        bufferedBytes = mpvFwBytes > 0 ? mpvFwBytes : max(0, osDownloaded)
        if mpvBufPct > 0 {
            bufferPercent = Int32(min(100, mpvBufPct))
        }
        notifyBufferStats(force: true)
    }

    private func notifyBufferStats(force: Bool = false) {
        let now = Date().timeIntervalSince1970
        if !force && (now - lastBufferNotifyTime) < 0.3 {
            return
        }
        lastBufferNotifyTime = now
        let speed = cacheSpeedBytesPerSec
        let bytes = bufferedBytes
        let pct = bufferPercent
        DispatchQueue.main.async { [weak self] in
            guard let self, !self.isDestroyed else { return }
            self.listener.onBufferStatsChanged(
                speedBytesPerSec: speed,
                bufferedBytes: bytes,
                bufferPercent: pct
            )
        }
    }

    private func refreshTracks() {
        stateLock.lock()
        let handle = mpv
        let destroyed = isDestroyed
        stateLock.unlock()
        guard let handle, !destroyed else { return }

        var count: Int64 = 0
        mpv_get_property(handle, "track-list/count", MPV_FORMAT_INT64, &count)

        var audioTracks: [IosPlayerTrackInfo] = []
        var subTracks: [IosPlayerTrackInfo] = []

        for idx in 0..<Int(count) {
            guard let typeStr = getStringProp(handle, "track-list/\(idx)/type") else { continue }
            var trackId: Int64 = 0
            mpv_get_property(handle, "track-list/\(idx)/id", MPV_FORMAT_INT64, &trackId)
            var selectedFlag: Int32 = 0
            mpv_get_property(handle, "track-list/\(idx)/selected", MPV_FORMAT_FLAG, &selectedFlag)
            let lang = getStringProp(handle, "track-list/\(idx)/lang")
            let title = getStringProp(handle, "track-list/\(idx)/title")
                ?? lang
                ?? "\(typeStr.capitalized) #\(trackId)"

            let info = IosPlayerTrackInfo(
                id: Int32(trackId),
                title: title,
                language: lang,
                isSelected: selectedFlag != 0
            )
            if typeStr == "audio" {
                audioTracks.append(info)
            } else if typeStr == "sub" {
                subTracks.append(info)
            }
        }

        DispatchQueue.main.async { [weak self] in
            guard let self, !self.isDestroyed else { return }
            self.listener.onTracksChanged(audioTracks: audioTracks, subtitleTracks: subTracks)
        }
    }

    private func getStringProp(_ handle: OpaquePointer, _ name: String) -> String? {
        guard let cStr = mpv_get_property_string(handle, name) else { return nil }
        defer { mpv_free(cStr) }
        return String(cString: cStr)
    }

    private func notifyState(forceNowPlaying: Bool = false) {
        let pos = currentPositionMs
        let dur = currentDurationMs
        let playing = !isPaused
        let buffering = isBuffering
        let err = lastError
        let subText = currentSubtitleText
        nowPlaying?.updatePlayback(
            positionMs: pos,
            durationMs: dur,
            isPlaying: playing,
            speed: currentSpeed,
            forcePublish: forceNowPlaying
        )
        DispatchQueue.main.async { [weak self] in
            guard let self, !self.isDestroyed else { return }
            UIApplication.shared.isIdleTimerDisabled = playing
            self.listener.onStateChanged(
                positionMs: pos,
                durationMs: dur,
                isPlaying: playing,
                isBuffering: buffering,
                errorMessage: err,
                currentSubtitleText: subText
            )
        }
    }

    func load(
        url: String,
        headers: [String: String],
        subtitles: [IosSubtitleItem],
        isEmbed: Bool,
        startPositionMs: Int64
    ) {
        commandQueue.async { [weak self] in
            guard let self else { return }
            self.stateLock.lock()
            let handle = self.mpv
            let destroyed = self.isDestroyed
            self.stateLock.unlock()
            guard let handle, !destroyed else { return }

            self.lastLoadedUrl = url
            self.lastLoadedHeaders = headers
            self.lastLoadedSubtitles = subtitles
            self.lastLoadedIsEmbed = isEmbed
            self.needsReloadOnForeground = false
            self.lastError = nil

            self.loadInternal(
                handle: handle,
                url: url,
                headers: headers,
                subtitles: subtitles,
                isEmbed: isEmbed,
                startPositionMs: startPositionMs
            )
        }
    }

    private func loadInternal(
        handle: OpaquePointer,
        url: String,
        headers: [String: String],
        subtitles: [IosSubtitleItem],
        isEmbed: Bool,
        startPositionMs: Int64
    ) {
        let lowerUrl = url.lowercased()
        let shouldProxy = lowerUrl.contains(".m3u8") || lowerUrl.hasPrefix("data:")
        let playUrl = shouldProxy
            ? LocalHttpProxyServer.shared.proxify(url: url, headers: headers)
            : url

        if !shouldProxy && !headers.isEmpty {
            var headerPairs: [String] = []
            for (k, v) in headers {
                let lk = k.lowercased()
                if lk == "user-agent" {
                    mpv_set_option_string(handle, "user-agent", v)
                } else if lk == "referer" || lk == "referrer" {
                    mpv_set_option_string(handle, "referrer", v)
                } else {
                    headerPairs.append("\(k): \(v)")
                }
            }
            mpv_set_option_string(handle, "http-header-fields", headerPairs.joined(separator: ","))
        } else {
            mpv_set_option_string(handle, "http-header-fields", "")
        }

        if startPositionMs > 1000 {
            self.pendingStartPositionMs = startPositionMs
            let startSec = String(format: "%.2f", Double(startPositionMs) / 1000.0)
            mpv_set_property_string(handle, "start", startSec)
        } else {
            self.pendingStartPositionMs = 0
            mpv_set_property_string(handle, "start", "0")
        }

        MainViewControllerKt.logFromSwift(
            level: "INFO",
            tag: "MPV",
            message: "Loading stream via \(shouldProxy ? "LocalProxy" : "Direct")"
        )

        self.sendCommand(handle, ["loadfile", playUrl, "replace"])

        for sub in subtitles where !sub.url.isEmpty {
            let subUrl = headers.isEmpty
                ? sub.url
                : LocalHttpProxyServer.shared.proxify(url: sub.url, headers: headers)
            self.sendCommand(handle, ["sub-add", subUrl, "auto", sub.label, sub.language])
        }
    }

    func play() {
        configureAudioSession()
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            var flag: Int32 = 0
            mpv_set_property(handle, "pause", MPV_FORMAT_FLAG, &flag)
        }
    }

    func pause() {
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            var flag: Int32 = 1
            mpv_set_property(handle, "pause", MPV_FORMAT_FLAG, &flag)
        }
    }

    func seekTo(positionMs: Int64) {
        let clampedMs = max(0, positionMs)
        currentPositionMs = clampedMs
        notifyState(forceNowPlaying: true)
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            let secStr = String(format: "%.3f", Double(clampedMs) / 1000.0)
            self.sendCommand(handle, ["seek", secStr, "absolute"])
        }
    }

    func setSpeed(rate: Double) {
        currentSpeed = rate
        notifyState(forceNowPlaying: true)
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            var val = rate
            mpv_set_property(handle, "speed", MPV_FORMAT_DOUBLE, &val)
        }
    }

    func selectAudioTrack(trackId: Int32) {
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            var val = Int64(trackId)
            mpv_set_property(handle, "aid", MPV_FORMAT_INT64, &val)
        }
    }

    func selectSubtitleTrack(trackId: Int32) {
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            if trackId <= 0 {
                mpv_set_property_string(handle, "sid", "no")
            } else {
                var val = Int64(trackId)
                mpv_set_property(handle, "sid", MPV_FORMAT_INT64, &val)
            }
        }
    }

    func setAspectMode(mode: String) {
        aspectMode = mode
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            self.applyAspect(handle, mode: mode)
        }
    }

    func setSubtitleStyle(
        scale: Double,
        delaySec: Double,
        verticalPos: Int32,
        isBold: Bool,
        textColorHex: String,
        outlineEnabled: Bool,
        outlineColorHex: String
    ) {
        subScale = scale
        subDelaySec = delaySec
        subPos = Int64(min(max(verticalPos, 50), 100))
        subBold = isBold
        subColorHex = textColorHex
        subOutlineEnabled = outlineEnabled
        subOutlineColorHex = outlineColorHex
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            self.applySubtitleStyle(handle)
        }
    }

    func setVolume(percent: Double) {
        let clamped = min(max(percent, 0.0), 200.0)
        volumePercent = clamped
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            var v = clamped
            mpv_set_property(handle, "volume", MPV_FORMAT_DOUBLE, &v)
        }
    }

    func setScreenBrightness(value: Double) {
        let clamped = CGFloat(min(max(value, 0.05), 1.0))
        DispatchQueue.main.async {
            UIScreen.main.brightness = clamped
        }
    }

    func updateNowPlaying(title: String, subtitle: String, artworkUrl: String?) {
        configureAudioSession()
        nowPlaying?.updateMetadata(title: title, subtitle: subtitle, artworkUrl: artworkUrl)
    }

    func addExternalSubtitle(pathOrUrl: String, title: String) {
        commandQueue.async { [weak self] in
            guard let self, let handle = self.mpv, !self.isDestroyed else { return }
            self.sendCommand(handle, ["sub-add", pathOrUrl, "select", title])
            self.refreshTracks()
        }
    }

    private func applyPersistedOptions(_ handle: OpaquePointer) {
        applyAspect(handle, mode: aspectMode)
        var vol = volumePercent
        mpv_set_property(handle, "volume", MPV_FORMAT_DOUBLE, &vol)
        applySubtitleStyle(handle)
        var spd = currentSpeed
        mpv_set_property(handle, "speed", MPV_FORMAT_DOUBLE, &spd)
    }

    private func applySubtitleStyle(_ handle: OpaquePointer) {
        var s = subScale
        var d = subDelaySec
        var pos = subPos
        var borderSize = subOutlineEnabled ? 2.5 : 0.0
        mpv_set_property(handle, "sub-scale", MPV_FORMAT_DOUBLE, &s)
        mpv_set_property(handle, "sub-delay", MPV_FORMAT_DOUBLE, &d)
        mpv_set_property(handle, "sub-pos", MPV_FORMAT_INT64, &pos)
        mpv_set_property_string(handle, "sub-bold", subBold ? "yes" : "no")
        mpv_set_property_string(handle, "sub-color", subColorHex)
        mpv_set_property(handle, "sub-border-size", MPV_FORMAT_DOUBLE, &borderSize)
        mpv_set_property_string(handle, "sub-border-color", subOutlineColorHex)
    }

    private func applyAspect(_ handle: OpaquePointer, mode: String) {
        switch mode.lowercased() {
        case "fill":
            var panscan = 1.0
            mpv_set_property(handle, "panscan", MPV_FORMAT_DOUBLE, &panscan)
            mpv_set_property_string(handle, "video-aspect-override", "-1")
        case "16:9":
            var panscan = 0.0
            mpv_set_property(handle, "panscan", MPV_FORMAT_DOUBLE, &panscan)
            mpv_set_property_string(handle, "video-aspect-override", "16:9")
        case "4:3":
            var panscan = 0.0
            mpv_set_property(handle, "panscan", MPV_FORMAT_DOUBLE, &panscan)
            mpv_set_property_string(handle, "video-aspect-override", "4:3")
        default:
            var panscan = 0.0
            mpv_set_property(handle, "panscan", MPV_FORMAT_DOUBLE, &panscan)
            mpv_set_property_string(handle, "video-aspect-override", "-1")
        }
    }

    private func forceViewportRefresh(_ handle: OpaquePointer) {
        var nudge = aspectMode.lowercased() == "fill" ? 0.999 : 0.001
        mpv_set_property(handle, "panscan", MPV_FORMAT_DOUBLE, &nudge)
        applyAspect(handle, mode: aspectMode)
        sendCommand(handle, ["osd-overlay", "1", "ass-events", ""])
    }

    func destroy() {
        stateLock.lock()
        if isDestroyed {
            stateLock.unlock()
            return
        }
        isDestroyed = true
        let handle = mpv
        mpv = nil
        stateLock.unlock()

        nowPlaying?.invalidate()
        nowPlaying = nil
        let observers = lifecycleObservers
        lifecycleObservers.removeAll()
        DispatchQueue.main.async { [weak self] in
            for obs in observers {
                NotificationCenter.default.removeObserver(obs)
            }
            UIApplication.shared.isIdleTimerDisabled = false
            self?.view.cancelPendingLayout()
        }

        if let handle {
            commandQueue.async { [weak self] in
                self?.sendCommand(handle, ["quit"])
                mpv_wakeup(handle)
            }
        }
    }

    private func sendCommand(_ handle: OpaquePointer, _ args: [String]) {
        var cargs: [UnsafePointer<CChar>?] = args.map { arg in
            arg.withCString { cStr in UnsafePointer(strdup(cStr)) }
        }
        cargs.append(nil)
        defer {
            for ptr in cargs where ptr != nil {
                free(UnsafeMutablePointer(mutating: ptr!))
            }
        }
        mpv_command(handle, &cargs)
    }
}

final class IosPlayerDriverImpl: NSObject, IosPlayerSwiftDriver {
    static let shared = IosPlayerDriverImpl()
    private override init() { super.init() }

    func createSession(
        useWebView: Bool,
        listener: IosPlayerEventListener
    ) -> IosPlayerSessionHandle {
        if useWebView {
            return IosWebViewPlayerSession(listener: listener)
        }
        return IosMpvPlayerSession(listener: listener)
    }
}
