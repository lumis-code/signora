import Foundation
import SignifyData

/// ЕДИНСТВЕННОЕ место, где выбирается хранилище журналов.
///
/// Решение Ассема 2026-12-04: приложение поддерживает iOS 16.2, а SwiftData есть только с iOS 17,
/// поэтому журналы на всех версиях iOS хранятся в JSON-файле `FileJournalStore` (проверен тестами,
/// включая чтение после перезапуска). Одно хранилище — прогресс не теряется при обновлении iOS.
/// Код `SwiftDataJournalStore` оставлен в SignifyData на будущее, приложение его не использует.
enum StorageProvider {
    static func journalStore() -> JournalStore {
        FileJournalStore(url: FileJournalStore.defaultURL())
    }
}
