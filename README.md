# Smart IR Pult

Infraqizil diodli Android telefonni universal pultga aylantiradi. Kotlin, Jetpack Compose, Hilt, Room. Android 8.0 va undan yangi.

## APK olish

1. GitHub'da **Actions → Android build** ga kiring.
2. Oxirgi yashil ishga tushirishni oching, pastda **SmartIrRemote-APK** ni yuklab oling.

Workflow har safar APK yasaydi, so'ng testlar va lint'ni ishga tushiradi (hisobotlar `reports` artifact'ida). Loyiha ikki xil ko'rinishda bo'lishi mumkin: fayllar repo ichida yoki bitta `SmartIrRemote-project.zip`.

`signing/smartir.jks` birinchi ishga tushishda yaratiladi va repo'da saqlanadi. Uni o'chirmang: usiz yangi APK eskisining ustiga o'rnatilmaydi.

## Modullar

| Modul | Vazifasi |
|---|---|
| `:core:engine` | Android'siz sof mantiq: protokollar, bazalarni o'qish, qidiruv. Testlari bilan |
| `:app` | Ekranlar, ma'lumotlar bazasi, taymer, IR uzatish |
| `:tools:bundler` | Flipper-IRDB'dan APK ichidagi bazani yasaydi (`app/src/main/assets/profiles/bundle.tsv`) |

## Bazani yangilash

`bundle.tsv` ni o'chirib, workflow'ni ishga tushiring: u bazani `android-build.yml` da yozilgan commit'dan qayta yasaydi. Yangiroq bazani olish uchun shu commit raqamini almashtiring.

Qo'lda yasash:

```
gradle :tools:bundler:run --args="<Flipper-IRDB papkasi> <chiqish papkasi>"
```

## Baza manbalari

- [Flipper-IRDB](https://github.com/UberGuidoZ/Flipper-IRDB), CC0-1.0. APK ichida.
- [irdb](https://github.com/probonopd/irdb). APK ichida emas, foydalanuvchi sozlamalardan yuklaydi. Litsenziyasi o'ziga xos: ilovani tarqatishdan oldin loyihaga issue orqali xabar berish va quyidagi matnni ilovada ko'rsatish shart (matn ilovada bor):
  > Contains/accesses irdb by Simon Peter and contributors, used under permission. For licensing details and for information on how to contribute to the database, see https://github.com/probonopd/irdb

Nimalar tekshirilgani [docs/STATUS.md](docs/STATUS.md) da.
