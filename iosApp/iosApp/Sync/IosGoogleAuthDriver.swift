import Foundation
import UIKit
import AuthenticationServices
import CryptoKit
import JkhxShared

final class IosGoogleAuthDriverImpl: NSObject, IosGoogleAuthSwiftDriver, ASWebAuthenticationPresentationContextProviding {
    static let shared = IosGoogleAuthDriverImpl()
    private var activeSession: ASWebAuthenticationSession?

    private override init() {
        super.init()
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        let window = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first(where: { $0.activationState == .foregroundActive })?
            .windows.first(where: { $0.isKeyWindow })
            ?? UIApplication.shared.connectedScenes
                .compactMap { $0 as? UIWindowScene }
                .first?.windows.first
        return window ?? ASPresentationAnchor()
    }

    func signIn(clientId: String, callback: IosGoogleAuthCallback) {
        let plistClientId = (Bundle.main.infoDictionary?["JKHXGoogleClientId"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let rawInput = clientId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanClientId = rawInput.isEmpty ? plistClientId : rawInput
        guard !cleanClientId.isEmpty else {
            callback.onError(message: "Chưa cấu hình iOS Google OAuth Client ID (vào mục Tuỳ chỉnh OAuth bên dưới hoặc cấu hình khi build).")
            return
        }

        let reversedScheme = cleanClientId.split(separator: ".").reversed().joined(separator: ".")
        let redirectUri = "\(reversedScheme):/oauth2redirect/google"

        let verifier = generateCodeVerifier()
        let challenge = generateCodeChallenge(from: verifier)

        var comps = URLComponents(string: "https://accounts.google.com/o/oauth2/v2/auth")!
        comps.queryItems = [
            URLQueryItem(name: "client_id", value: cleanClientId),
            URLQueryItem(name: "redirect_uri", value: redirectUri),
            URLQueryItem(name: "response_type", value: "code"),
            URLQueryItem(name: "scope", value: "openid email profile https://www.googleapis.com/auth/drive.appdata"),
            URLQueryItem(name: "access_type", value: "offline"),
            URLQueryItem(name: "prompt", value: "consent"),
            URLQueryItem(name: "code_challenge", value: challenge),
            URLQueryItem(name: "code_challenge_method", value: "S256")
        ]

        guard let authUrl = comps.url else {
            callback.onError(message: "Invalid OAuth URL")
            return
        }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            let session = ASWebAuthenticationSession(
                url: authUrl,
                callbackURLScheme: reversedScheme
            ) { [weak self] callbackUrl, error in
                self?.activeSession = nil
                if let error {
                    callback.onError(message: error.localizedDescription)
                    return
                }
                guard let callbackUrl,
                      let urlComps = URLComponents(url: callbackUrl, resolvingAgainstBaseURL: false),
                      let code = urlComps.queryItems?.first(where: { $0.name == "code" })?.value else {
                    callback.onError(message: "Missing authorization code")
                    return
                }
                self?.exchangeCodeForTokens(
                    clientId: cleanClientId,
                    code: code,
                    verifier: verifier,
                    redirectUri: redirectUri,
                    callback: callback
                )
            }
            session.presentationContextProvider = self
            session.prefersEphemeralWebBrowserSession = false
            self.activeSession = session
            if !session.start() {
                self.activeSession = nil
                callback.onError(message: "Cannot start ASWebAuthenticationSession")
            }
        }
    }

    private func exchangeCodeForTokens(
        clientId: String,
        code: String,
        verifier: String,
        redirectUri: String,
        callback: IosGoogleAuthCallback
    ) {
        guard let tokenUrl = URL(string: "https://oauth2.googleapis.com/token") else {
            callback.onError(message: "Invalid token URL")
            return
        }
        var req = URLRequest(url: tokenUrl)
        req.httpMethod = "POST"
        req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")

        var formComps = URLComponents()
        formComps.queryItems = [
            URLQueryItem(name: "client_id", value: clientId),
            URLQueryItem(name: "code", value: code),
            URLQueryItem(name: "code_verifier", value: verifier),
            URLQueryItem(name: "grant_type", value: "authorization_code"),
            URLQueryItem(name: "redirect_uri", value: redirectUri)
        ]
        req.httpBody = formComps.percentEncodedQuery?.data(using: .utf8)

        URLSession.shared.dataTask(with: req) { [weak self] data, response, error in
            if let error {
                callback.onError(message: error.localizedDescription)
                return
            }
            guard let data,
                  let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let accessToken = json["access_token"] as? String else {
                let errText = data.flatMap { String(data: $0, encoding: .utf8) } ?? "Token exchange failed"
                callback.onError(message: errText)
                return
            }
            let refreshToken = json["refresh_token"] as? String ?? ""
            self?.fetchUserEmail(accessToken: accessToken, refreshToken: refreshToken, callback: callback)
        }.resume()
    }

    private func fetchUserEmail(
        accessToken: String,
        refreshToken: String,
        callback: IosGoogleAuthCallback
    ) {
        guard let url = URL(string: "https://www.googleapis.com/oauth2/v3/userinfo") else {
            callback.onSuccess(email: "Google User", accessToken: accessToken, refreshToken: refreshToken)
            return
        }
        var req = URLRequest(url: url)
        req.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        URLSession.shared.dataTask(with: req) { data, _, _ in
            var email = "Google User"
            if let data,
               let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let fetched = json["email"] as? String, !fetched.isEmpty {
                email = fetched
            }
            callback.onSuccess(email: email, accessToken: accessToken, refreshToken: refreshToken)
        }.resume()
    }

    private func generateCodeVerifier() -> String {
        var bytes = [UInt8](repeating: 0, count: 48)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes).base64UrlEncoded()
    }

    private func generateCodeChallenge(from verifier: String) -> String {
        let hash = SHA256.hash(data: Data(verifier.utf8))
        return Data(hash).base64UrlEncoded()
    }
}

private extension Data {
    func base64UrlEncoded() -> String {
        return base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }
}
