# Holat: 1.3.0 (versionCode 3)

## VERIFIED

GitHub Actions'da (release APK, R8 bilan) va Android 11 emulyatorida tekshirilgan.

| Nima | Qanday tekshirilgan |
|---|---|
| Kompilyatsiya, R8, lint | 0 xato, 24 ta ogohlantirish (asosan yangiroq kutubxona versiyalari haqida) |
| Protokollar, kodni tanish, bazani o'qish, qidiruv | `:core:engine` unit testlari. Sharp signali haqiqiy pult yozuvi bilan solishtirilgan |
| Baza formulalari | irdb kodlari Flipper-IRDB'dagi yozib olingan signallar bilan solishtirilgan, har protokolda mosliklar bor |
| 1.2 versiyadan yangilanish | Emulyator: saqlangan pult, almashtirilgan tugma va makro joyida qoldi, eski keraksiz profillar o'chdi |
| 1.2 zaxira faylini o'qish | Unit test |
| Brend, model, avto qidiruv, TOPDIM, tasdiqlash, saqlash | Emulyator, signal yuborishga o'xshatilgan uzatkich bilan |
| Pult ekrani, bosib turish, ovoz tugmalari, tugma kodini almashtirish, ulashish oynasi | Emulyator |
| Taymer | Emulyator: budilnik ro'yxatga olindi. Ilova fonda turganda taymer buyruq bilan ishga tushirildi va tugma yuborildi (30 daqiqa kutilmagan) |
| irdb yuklash | Emulyator: 2662 ta pult qo'shildi |
| Til, mavzu, ekranni aylantirish | Emulyator |

## IMPLEMENTED-UNVERIFIED

- **Haqiqiy IR diod bilan sinov.** Emulyatorda IR yo'q, shuning uchun hech bir signal haqiqiy televizor yoki konditsionerda sinalmagan.
- Turbo tezligi (har kodga 0,15 s) haqiqiy telefonda. Telefon signalni sekinroq chiqarsa, qidiruv o'zi sekinlashadi.
- RC5/RC6 toggle biti Philips qurilmalarida.
- Taymer Xiaomi/HyperOS'da: tizim fondagi ilovani yopsa, kechikishi mumkin. Ilovaga "Avtozapusk" ruxsatini bering.
- Zaxirani fayl tanlash oynasi orqali saqlash va tiklash. Fayl mazmuni testlangan, oynaning o'zi yo'q.
- Holatli konditsioner paneli (harorat va rejim) mantiqi testlangan, ekrani qurilmada ko'rilmagan.

## NOT-IMPLEMENTED

- Konditsioner signalini noldan yasash (Gree, Midea va boshqalar). Faqat bazada yozilgan tugmalar ishlaydi.
- Original pultdan kod o'qish: telefonlarda IR qabul qilgich yo'q.
- Wi-Fi yoki Bluetooth orqali boshqariladigan qurilmalar.
- Tugmalar joyini sudrab o'zgartirish.
