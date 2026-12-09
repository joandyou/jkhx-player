import Foundation
import AVFoundation
import JkhxShared

final class IosTtsEngine: NSObject, IosTtsSwiftDriver, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    static let shared = IosTtsEngine()

    private let synthesizer = AVSpeechSynthesizer()
    private let audioEngine = AVAudioEngine()
    private let playerNode = AVAudioPlayerNode()
    private var isEngineAttached = false
    private var connectedFormat: AVAudioFormat?
    private var fallbackAudioPlayer: AVAudioPlayer?
    private var speakingListener: IosTtsSpeakingListener?
    private var activePlayToken: Int = 0

    private override init() {
        super.init()
        synthesizer.delegate = self
        synthesizer.usesApplicationAudioSession = true
    }

    func setSpeakingListener(listener: IosTtsSpeakingListener?) {
        DispatchQueue.main.async { [weak self] in
            self?.speakingListener = listener
        }
    }

    private func ensureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try session.setActive(true)
        } catch {
            // Ignore transient session errors so playback is not interrupted
        }
    }

    private func ensureEngineStarted(for format: AVAudioFormat) throws {
        ensureAudioSession()
        if !isEngineAttached {
            audioEngine.attach(playerNode)
            isEngineAttached = true
        }
        let formatChanged = connectedFormat == nil ||
            connectedFormat?.sampleRate != format.sampleRate ||
            connectedFormat?.channelCount != format.channelCount
        if formatChanged {
            audioEngine.disconnectNodeOutput(playerNode)
            audioEngine.connect(playerNode, to: audioEngine.mainMixerNode, format: format)
            connectedFormat = format
        }
        if !audioEngine.isRunning {
            try audioEngine.start()
        }
    }

    func speak(text: String, language: String, rate: Double) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.stopInternal(notifyIdle: false)
            self.ensureAudioSession()
            let utterance = AVSpeechUtterance(string: trimmed)
            let voice = AVSpeechSynthesisVoice(language: language)
                ?? AVSpeechSynthesisVoice(language: "vi-VN")
                ?? AVSpeechSynthesisVoice(language: "en-US")
            utterance.voice = voice
            let scaledRate = AVSpeechUtteranceDefaultSpeechRate * Float(rate)
            utterance.rate = min(max(scaledRate, AVSpeechUtteranceMinimumSpeechRate), AVSpeechUtteranceMaximumSpeechRate)
            self.synthesizer.speak(utterance)
        }
    }

    func playAudioBytes(bytes: KotlinByteArray) {
        let count = Int(bytes.size)
        guard count > 0 else { return }
        var raw = [UInt8](repeating: 0, count: count)
        for i in 0..<count {
            raw[i] = UInt8(bitPattern: bytes.get(index: Int32(i)))
        }
        let data = Data(raw)

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.stopInternal(notifyIdle: false)
            self.activePlayToken += 1
            let token = self.activePlayToken

            let isWav = data.count >= 4 &&
                data[0] == 0x52 && data[1] == 0x49 && data[2] == 0x46 && data[3] == 0x46
            let ext = isWav ? "wav" : "mp3"
            let tempUrl = URL(fileURLWithPath: NSTemporaryDirectory())
                .appendingPathComponent("jkhx_tts_\(token).\(ext)")

            do {
                try data.write(to: tempUrl, options: .atomic)
                defer { try? FileManager.default.removeItem(at: tempUrl) }

                let audioFile = try AVAudioFile(forReading: tempUrl)
                let frameCount = AVAudioFrameCount(audioFile.length)
                guard frameCount > 0,
                      let buffer = AVAudioPCMBuffer(pcmFormat: audioFile.processingFormat, frameCapacity: frameCount) else {
                    self.speakingListener?.onSpeakingChanged(isSpeaking: false)
                    return
                }
                try audioFile.read(into: buffer)
                try self.ensureEngineStarted(for: audioFile.processingFormat)

                self.speakingListener?.onSpeakingChanged(isSpeaking: true)
                self.playerNode.scheduleBuffer(buffer, at: nil, options: []) { [weak self] in
                    DispatchQueue.main.async {
                        guard let self, self.activePlayToken == token else { return }
                        self.speakingListener?.onSpeakingChanged(isSpeaking: false)
                    }
                }
                if !self.playerNode.isPlaying {
                    self.playerNode.play()
                }
            } catch {
                self.playWithFallbackPlayer(data: data, token: token)
            }
        }
    }

    private func playWithFallbackPlayer(data: Data, token: Int) {
        guard activePlayToken == token else { return }
        ensureAudioSession()
        do {
            let player = try AVAudioPlayer(data: data)
            player.delegate = self
            player.prepareToPlay()
            if player.play() {
                fallbackAudioPlayer = player
                speakingListener?.onSpeakingChanged(isSpeaking: true)
            } else {
                speakingListener?.onSpeakingChanged(isSpeaking: false)
            }
        } catch {
            speakingListener?.onSpeakingChanged(isSpeaking: false)
        }
    }

    func stop() {
        DispatchQueue.main.async { [weak self] in
            self?.stopInternal(notifyIdle: true)
        }
    }

    private func stopInternal(notifyIdle: Bool) {
        activePlayToken += 1
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        if playerNode.isPlaying {
            playerNode.stop()
        }
        if let player = fallbackAudioPlayer {
            if player.isPlaying {
                player.stop()
            }
            fallbackAudioPlayer = nil
        }
        if notifyIdle {
            speakingListener?.onSpeakingChanged(isSpeaking: false)
        }
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didStart utterance: AVSpeechUtterance) {
        speakingListener?.onSpeakingChanged(isSpeaking: true)
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        speakingListener?.onSpeakingChanged(isSpeaking: false)
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        speakingListener?.onSpeakingChanged(isSpeaking: false)
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        fallbackAudioPlayer = nil
        speakingListener?.onSpeakingChanged(isSpeaking: false)
    }

    func audioPlayerDecodeErrorDidOccur(_ player: AVAudioPlayer, error: Error?) {
        fallbackAudioPlayer = nil
        speakingListener?.onSpeakingChanged(isSpeaking: false)
    }
}
