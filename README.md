# TudyWorth

Eşyaların üzerinde small caps toplam satış değerini gösteren, istiflemeyi bozmayan değer sistemi ve Türkçe `/para` & `/pay` ekonomi eklentisi.

## Öne Çıkan Özellikler

- Tüm eşyalarda yığın miktarına göre anlık hesaplanan small caps `ᴅᴇɢᴇʀ: $<miktar>` açıklaması
- Farklı yığın boyutlarındaki eşyaların sorunsuz birleşmesini sağlayan akıllı istifleme (stacking) desteği
- `/worthtoggle` ile değer yazısını oyuncu bazlı açıp kapatma (SQLite kalıcı)
- Türkçe ve kısaltmalı (`K`, `M`, `B`, `T`) `/para`, `/bakiye` ve `/pay` komutları
- TudySell için birim değer API'si (`getUnitWorth`)

## Komutlar

| Komut | Türkçe Alias | Açıklama |
| :--- | :--- | :--- |
| `/worth` | `/deger` | Elindeki eşyanın birim ve toplam satış değerini gösterir |
| `/worthtoggle` | `/degerac, /degerkapat` | Eşya üzerindeki değer satırını açar veya kapatır |
| `/para [oyuncu]` | `/bakiye, /bal, /balance` | Kendi veya başka bir oyuncunun bakiyesini gösterir |
| `/pay <oyuncu> <miktar>` | `/paragonder` | Başka bir oyuncuya para gönderir |
| `/tudyworth reload` | `—` | Yapılandırma, fiyat listesi ve mesajları yeniler |

## Yetkiler (Permissions)

| Yetki | Varsayılan | Açıklama |
| :--- | :---: | :--- |
| `tudyworth.admin` | `op` | Eklenti yapılandırmasını yenileme yetkisi |

## Kurulum

### Gereksinimler
- Paper 26.4.1+ & Java 25
- Vault (ekonomi işlemleri için)

### Adımlar
1. En güncel `TudyWorth-1.0.jar` dosyasını [Releases](https://github.com/TudyProjects/TudyWorth/releases/latest) sayfasından indirin.
2. İndirdiğiniz `.jar` dosyasını sunucunuzun `plugins/` klasörüne atın.
3. Sunucuyu başlatın; `plugins/TudyWorth/` altında yapılandırma ve veri dosyaları otomatik oluşturulur.
4. `config.yml` üzerinden ayarları ve isteğe bağlı `auto-update: true` otomatik güncelleme seçeneğini düzenleyin.

---
**Geliştirici:** `tudy314` · **Seri:** [TudyProjects](https://github.com/TudyProjects)
