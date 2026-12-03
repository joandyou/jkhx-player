import Foundation
import UIKit
import MediaPlayer

final class IosNowPlayingController {
    private struct RemoteCommandTarget {
        let command: MPRemoteCommand
        let token: Any
    }

    private let onPlay: () -> Void
    private let onPause: () -> Void
    private let onSeekToMs: (Int64) -> Void
    private let onSeekByMs: (Int64) -> Void

    private var title: String = "JKHX Player"
    private var subtitle: String = ""
    private var currentArtworkUrl: String?
    private var currentArtworkImage: UIImage?
    private var artworkTask: URLSessionDataTask?
    private let artworkCache = NSCache<NSString, UIImage>()

    private var positionMs: Int64 = 0
    private var durationMs: Int64 = 0
    private var isPlaying: Bool = false
    private var speed: Double = 1.0
    private var lastPublishedPlaying: Bool?
    private var lastPublishedAt: TimeInterval = 0

    private var remoteTargets: [RemoteCommandTarget] = []
    private var isInvalidated = false

    init(
        onPlay: @escaping () -> Void,
        onPause: @escaping () -> Void,
        onSeekToMs: @escaping (Int64) -> Void,
        onSeekByMs: @escaping (Int64) -> Void
    ) {
        self.onPlay = onPlay
        self.onPause = onPause
        self.onSeekToMs = onSeekToMs
        self.onSeekByMs = onSeekByMs
        DispatchQueue.main.async { [weak self] in
            self?.configureRemoteCommands()
        }
    }

    deinit {
        invalidate()
    }

    func updateMetadata(title: String, subtitle: String, artworkUrl: String?) {
        DispatchQueue.main.async { [weak self] in
            guard let self, !self.isInvalidated else { return }
            self.title = title.trimmingCharacters(in: .whitespacesAndNewlines)
            self.subtitle = subtitle.trimmingCharacters(in: .whitespacesAndNewlines)

            let normalizedUrl = artworkUrl?.trimmingCharacters(in: .whitespacesAndNewlines)
            if normalizedUrl != self.currentArtworkUrl {
                self.currentArtworkUrl = normalizedUrl
                self.currentArtworkImage = nil
                self.artworkTask?.cancel()
                self.artworkTask = nil

                if let urlStr = normalizedUrl, !urlStr.isEmpty {
                    if let cached = self.artworkCache.object(forKey: urlStr as NSString) {
                        self.currentArtworkImage = cached
                    } else if let url = URL(string: urlStr) {
                        let task = URLSession.shared.dataTask(with: url) { [weak self] data, _, _ in
                            guard let self, !self.isInvalidated, let data, let img = UIImage(data: data) else { return }
                            self.artworkCache.setObject(img, forKey: urlStr as NSString)
                            DispatchQueue.main.async { [weak self] in
                                guard let self, !self.isInvalidated, self.currentArtworkUrl == urlStr else { return }
                                self.currentArtworkImage = img
                                self.publishNowPlaying()
                            }
                        }
                        self.artworkTask = task
                        task.resume()
                    }
                }
            }
            self.publishNowPlaying()
        }
    }

    func updatePlayback(positionMs: Int64, durationMs: Int64, isPlaying: Bool, speed: Double, forcePublish: Bool = false) {
        DispatchQueue.main.async { [weak self] in
            guard let self, !self.isInvalidated else { return }
            let now = CACurrentMediaTime()
            let stateChanged = self.lastPublishedPlaying != isPlaying || abs(self.speed - speed) > 0.01
            self.positionMs = max(0, positionMs)
            self.durationMs = max(0, durationMs)
            self.isPlaying = isPlaying
            self.speed = speed

            if forcePublish || stateChanged || (now - self.lastPublishedAt) >= 1.0 {
                self.publishNowPlaying()
            }
        }
    }

    private func publishNowPlaying() {
        guard !isInvalidated else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: title.isEmpty ? "JKHX Player" : title,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(positionMs) / 1000.0,
            MPMediaItemPropertyPlaybackDuration: Double(durationMs) / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? speed : 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: speed
        ]
        if !subtitle.isEmpty {
            info[MPMediaItemPropertyArtist] = subtitle
        }
        if let img = currentArtworkImage {
            info[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: img.size) { _ in img }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        if #available(iOS 13.0, *) {
            MPNowPlayingInfoCenter.default().playbackState = isPlaying ? .playing : .paused
        }
        lastPublishedPlaying = isPlaying
        lastPublishedAt = CACurrentMediaTime()
    }

    private func configureRemoteCommands() {
        guard !isInvalidated else { return }
        let center = MPRemoteCommandCenter.shared()

        func add(_ command: MPRemoteCommand, _ handler: @escaping (MPRemoteCommandEvent) -> MPRemoteCommandHandlerStatus) {
            command.isEnabled = true
            let token = command.addTarget(handler: handler)
            remoteTargets.append(RemoteCommandTarget(command: command, token: token))
        }

        add(center.playCommand) { [weak self] _ in
            self?.onPlay()
            return .success
        }
        add(center.pauseCommand) { [weak self] _ in
            self?.onPause()
            return .success
        }
        add(center.togglePlayPauseCommand) { [weak self] _ in
            guard let self else { return .commandFailed }
            if self.isPlaying { self.onPause() } else { self.onPlay() }
            return .success
        }
        center.skipForwardCommand.preferredIntervals = [10]
        add(center.skipForwardCommand) { [weak self] _ in
            self?.onSeekByMs(10_000)
            return .success
        }
        center.skipBackwardCommand.preferredIntervals = [10]
        add(center.skipBackwardCommand) { [weak self] _ in
            self?.onSeekByMs(-10_000)
            return .success
        }
        add(center.changePlaybackPositionCommand) { [weak self] event in
            guard let self, let posEvent = event as? MPChangePlaybackPositionCommandEvent else {
                return .commandFailed
            }
            self.onSeekToMs(Int64(max(0, posEvent.positionTime * 1000.0)))
            return .success
        }
    }

    func invalidate() {
        let cleanup = { [weak self] in
            guard let self, !self.isInvalidated else { return }
            self.isInvalidated = true
            self.artworkTask?.cancel()
            self.artworkTask = nil
            for entry in self.remoteTargets {
                entry.command.removeTarget(entry.token)
            }
            self.remoteTargets.removeAll()
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            if #available(iOS 13.0, *) {
                MPNowPlayingInfoCenter.default().playbackState = .stopped
            }
        }
        if Thread.isMainThread {
            cleanup()
        } else {
            DispatchQueue.main.async(execute: cleanup)
        }
    }
}
