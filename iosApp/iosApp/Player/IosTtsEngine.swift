import Foundation
import AVFoundation
import JkhxShared

final class IosTtsEngine: NSObject, IosTtsSwiftDriver, AVSpeechSynthesizerDelegate {
    static let shared = IosTtsEngine()

    private let synthesizer = AVSpeechSynthesizer()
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
            if self.synthesizer.isSpeaking {
                self.synthesizer.stopSpeaking(at: .immediate)
            }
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

    func stop() {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            if self.synthesizer.isSpeaking {
                self.synthesizer.stopSpeaking(at: .immediate)
            }
            self.speakingListener?.onSpeakingChanged(isSpeaking: false)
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
}
