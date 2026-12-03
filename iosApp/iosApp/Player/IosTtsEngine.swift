import Foundation
import AVFoundation
import JkhxShared

final class IosTtsEngine: NSObject, IosTtsSwiftDriver, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    static let shared = IosTtsEngine()

    private let synthesizer = AVSpeechSynthesizer()
    private var audioPlayer: AVAudioPlayer?
    private var speakingListener: IosTtsSpeakingListener?

    private override init() {
        super.init()
        synthesizer.delegate = self
    }

    func setSpeakingListener(listener: IosTtsSpeakingListener?) {
        DispatchQueue.main.async { [weak self] in
            self?.speakingListener = listener
        }
    }

    func speak(text: String, language: String, rate: Double) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.stopInternal(notifyIdle: false)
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
            do {
                let player = try AVAudioPlayer(data: data)
                player.delegate = self
                player.prepareToPlay()
                if player.play() {
                    self.audioPlayer = player
                    self.speakingListener?.onSpeakingChanged(isSpeaking: true)
                } else {
                    self.speakingListener?.onSpeakingChanged(isSpeaking: false)
                }
            } catch {
                self.speakingListener?.onSpeakingChanged(isSpeaking: false)
            }
        }
    }

    func stop() {
        DispatchQueue.main.async { [weak self] in
            self?.stopInternal(notifyIdle: true)
        }
    }

    private func stopInternal(notifyIdle: Bool) {
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        if let player = audioPlayer {
            if player.isPlaying {
                player.stop()
            }
            audioPlayer = nil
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
        audioPlayer = nil
        speakingListener?.onSpeakingChanged(isSpeaking: false)
    }

    func audioPlayerDecodeErrorDidOccur(_ player: AVAudioPlayer, error: Error?) {
        audioPlayer = nil
        speakingListener?.onSpeakingChanged(isSpeaking: false)
    }
}
