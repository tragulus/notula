// Notula Mac 0.2.15: pembantu kecil untuk model bahasa Apple di perangkat (Foundation Models, Apple Intelligence).
//   notula-ai status                         -> "tersedia", "tersedia-tanpa-id", atau "tidak: <alasan>"
//   notula-ai generate <instruksi> <prompt>  -> jawaban model ke stdout
// Dibangun dengan SDK macOS 26 bila ada di mesin CI; framework ditautkan lemah sehingga tetap jalan (melapor
// "tidak") di macOS 12–15. Tanpa SDK 26 pembantu tetap dibangun dan selalu melapor "tidak".
import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

func fail(_ msg: String, _ code: Int32 = 1) -> Never {
    FileHandle.standardError.write((msg + "\n").data(using: .utf8)!)
    exit(code)
}

let args = CommandLine.arguments
let cmd = args.count > 1 ? args[1] : "status"

#if canImport(FoundationModels)
@available(macOS 26.0, *)
func appleStatus() -> String {
    let model = SystemLanguageModel.default
    switch model.availability {
    case .available:
        let id = model.supportedLanguages.contains { $0.languageCode?.identifier == "id" }
        return id ? "tersedia" : "tersedia-tanpa-id"
    case .unavailable(let reason):
        switch reason {
        case .deviceNotEligible: return "tidak: Mac ini tidak mendukung Apple Intelligence"
        case .appleIntelligenceNotEnabled: return "tidak: Apple Intelligence belum dinyalakan di Pengaturan Sistem"
        case .modelNotReady: return "tidak: model Apple sedang diunduh macOS"
        @unknown default: return "tidak: \(reason)"
        }
    }
}

@available(macOS 26.0, *)
func appleGenerate(_ instructions: String, _ prompt: String) async throws -> String {
    let session = LanguageModelSession(instructions: instructions)
    let options = GenerationOptions(temperature: 0.2, maximumResponseTokens: 1024)
    let response = try await session.respond(to: prompt, options: options)
    return response.content
}
#endif

func readFile(_ path: String) -> String {
    guard let s = try? String(contentsOfFile: path, encoding: .utf8) else { fail("berkas tidak terbaca: \(path)", 2) }
    return s
}

switch cmd {
case "status":
    #if canImport(FoundationModels)
    if #available(macOS 26.0, *) {
        print(appleStatus())
    } else {
        print("tidak: perlu macOS 26 (Tahoe) atau lebih baru")
    }
    #else
    print("tidak: Notula versi ini dibangun tanpa dukungan Apple Intelligence")
    #endif
case "generate":
    guard args.count >= 4 else { fail("pakai: notula-ai generate <instruksi> <prompt>", 2) }
    let instructions = readFile(args[2])
    let prompt = readFile(args[3])
    #if canImport(FoundationModels)
    if #available(macOS 26.0, *) {
        do {
            print(try await appleGenerate(instructions, prompt))
        } catch {
            fail("model Apple gagal: \(error)", 3)
        }
    } else {
        fail("perlu macOS 26 atau lebih baru", 4)
    }
    #else
    fail("dibangun tanpa dukungan Apple Intelligence", 4)
    #endif
default:
    fail("perintah tidak dikenal: \(cmd)", 2)
}
