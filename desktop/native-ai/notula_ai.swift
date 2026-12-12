// Notula Mac 0.2.15: pembantu kecil untuk model bahasa Apple di perangkat (Foundation Models, Apple Intelligence).
//   notula-ai status                         -> "tersedia", "tersedia-tanpa-id", atau "tidak: <alasan>"
//   notula-ai generate <instruksi> <prompt>  -> jawaban model ke stdout
//   notula-ai generate-notes <instruksi> <prompt> -> (0.2.16) catatan rapat sebagai JSON berskema (guided generation):
//       {"ringkasan", "topik":[{"judul","poin":[{"teks","waktu"}]}], "keputusan":[{"teks","waktu"}],
//        "tindak_lanjut":[{"tugas","siapa","tenggat","waktu"}]}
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

/// 0.2.16: skema catatan rapat. Model Apple hanya bisa menjawab dalam bentuk ini, lalu app Notula yang menyusunnya.
@available(macOS 26.0, *)
func notesSchema() throws -> GenerationSchema {
    func text(_ name: String, _ desc: String) -> DynamicGenerationSchema.Property {
        .init(name: name, description: desc, schema: DynamicGenerationSchema(type: String.self))
    }
    let waktu = text("waktu", "waktu di awal baris transkrip yang menjadi dasar, misalnya 12:34; kosong bila tidak jelas")
    let poin = DynamicGenerationSchema(name: "Poin", properties: [
        text("teks", "satu kalimat pendek: fakta, angka, atau pendapat penting"), waktu,
    ])
    let topik = DynamicGenerationSchema(name: "Topik", properties: [
        text("judul", "judul pokok bahasan, 2 sampai 6 kata"),
        .init(name: "poin", description: "1 sampai 5 poin", schema: DynamicGenerationSchema(arrayOf: DynamicGenerationSchema(referenceTo: "Poin"), minimumElements: 1, maximumElements: 5)),
    ])
    let aksi = DynamicGenerationSchema(name: "Aksi", properties: [
        text("tugas", "tugas yang harus dikerjakan setelah rapat"),
        text("siapa", "nama atau sebutan orang seperti di transkrip; kosong bila tidak jelas"),
        text("tenggat", "tenggat seperti diucapkan; kosong bila tidak disebut"),
        waktu,
    ])
    let root = DynamicGenerationSchema(name: "Catatan", properties: [
        text("ringkasan", "2 sampai 3 kalimat tentang inti bagian rapat ini"),
        .init(name: "topik", description: "1 sampai 5 pokok bahasan, urut sesuai jalannya rapat", schema: DynamicGenerationSchema(arrayOf: DynamicGenerationSchema(referenceTo: "Topik"), minimumElements: 1, maximumElements: 5)),
        .init(name: "keputusan", description: "hanya hal yang benar-benar disepakati; kosong bila tidak ada", schema: DynamicGenerationSchema(arrayOf: DynamicGenerationSchema(referenceTo: "Poin"))),
        .init(name: "tindak_lanjut", description: "tugas setelah rapat; kosong bila tidak ada", schema: DynamicGenerationSchema(arrayOf: DynamicGenerationSchema(referenceTo: "Aksi"))),
    ])
    return try GenerationSchema(root: root, dependencies: [poin, topik, aksi])
}

@available(macOS 26.0, *)
func appleGenerateNotes(_ instructions: String, _ prompt: String) async throws -> String {
    let schema: GenerationSchema
    do {
        schema = try notesSchema()
    } catch {
        // Skema ditolak SDK: jawaban biasa; app tetap bisa membaca JSON dari teks.
        FileHandle.standardError.write("skema catatan ditolak: \(error)\n".data(using: .utf8)!)
        return try await appleGenerate(instructions, prompt)
    }
    let session = LanguageModelSession(instructions: instructions)
    let options = GenerationOptions(temperature: 0.2, maximumResponseTokens: 1800)
    let response = try await session.respond(to: prompt, schema: schema, includeSchemaInPrompt: true, options: options)
    return response.content.jsonString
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
case "generate", "generate-notes":
    guard args.count >= 4 else { fail("pakai: notula-ai \(cmd) <instruksi> <prompt>", 2) }
    let instructions = readFile(args[2])
    let prompt = readFile(args[3])
    #if canImport(FoundationModels)
    if #available(macOS 26.0, *) {
        do {
            if cmd == "generate-notes" {
                print(try await appleGenerateNotes(instructions, prompt))
            } else {
                print(try await appleGenerate(instructions, prompt))
            }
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
