import Foundation
import SignifyData

/// ЕДИНСТВЕННОЕ место, где выбирается хранилище журналов.
///
/// По утверждённому плану — SwiftData. Запасной вариант (одна строка) — JSON-файл
/// `FileJournalStore`: он проверен тестами на Linux, включая чтение после перезапуска.
enum StorageProvider {
    static func journalStore() -> JournalStore {
        do {
            return try SwiftDataJournalStore()
        } catch {
            // SwiftData не открылась (например, повреждена база): не теряем запуск, пишем в JSON-файл.
            assertionFailure("SwiftData не открылась: \(error)")
            return FileJournalStore(url: FileJournalStore.defaultURL())
        }
    }
}
