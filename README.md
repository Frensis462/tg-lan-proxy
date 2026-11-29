# TG LAN Proxy

Android-приложение для подключения Telegram к MTProto-прокси, запущенному на компьютере в домашней локальной сети (ПК по Ethernet, телефон по Wi-Fi — или в любой другой комбинации, где оба устройства в одной сети).

Тёмная тема в стиле Telegram, проверка доступности прокси, QR-код, ссылка `tg://proxy` и встроенная пошаговая инструкция по настройке Windows-ПК.

## Возможности

- Поля «сервер / порт / secret» с автосохранением значений
- Проверка доступности прокси (TCP-сокет, таймаут 1,5 с) — до подключения
- Кнопка «Подключить Telegram»: открывает `tg://proxy?...`, при отсутствии Telegram — `https://t.me/proxy?...`
- Генерация QR-кода текущих настроек (zxing, уровень коррекции H) — можно отсканировать прямо в Telegram
- Копирование ссылки `tg://proxy` в буфер обмена
- Предупреждение, если в поле сервера введён `127.0.0.1` (самая частая ошибка)
- Встроенная инструкция по настройке ПК (те же шаги, что ниже)
- Ни рекламы, ни трекеров, ни лишних разрешений — только `INTERNET`

## Сборка из исходников (без Gradle)

Требования: JDK 17+, Android build-tools 35.x, платформа android-35 (`android.jar`).

```bash
git clone https://github.com/Frensis462/tg-lan-proxy.git
cd tg-lan-proxy
BT=/path/to/build-tools/35.0.1 \
PLATFORM=/path/to/platforms/android-35/android.jar \
bash build_apk.sh
```

Скрипт сам скачает `zxing-core-3.5.3.jar` в `libs/`, скомпилирует ресурсы и Java (aapt2 → javac → d8), упакует, выровняет и подпишет APK. Если `keystore/tglan.keystore` отсутствует — создаст новый (пароль по умолчанию меняется переменной `KS_PASS`).

Готовый файл: `TG-LAN-Proxy-v1.1.apk`. Установка: «Настройки → Безопасность → Установка приложений из неизвестных источников», затем открыть APK.

> Примечание: приложения, подписанные разными ключами, не могут обновлять друг друга. Keystore в репозиторий не входит, поэтому ваша сборка будет подписана вашим ключом — это нормально для локальной установки.

## Настройка ПК: полная инструкция

Все команды выполняются на ПК под Windows, в PowerShell **от имени администратора**.

### Шаг 1. Узнайте IP компьютера

```powershell
ipconfig
```

Найдите раздел адаптера **Ethernet** и строку **IPv4-адрес** — например, `192.168.1.50`. Это адрес сервера, который нужно ввести в приложении.

### Шаг 2. Проверьте, на каком адресе работает прокси

```powershell
netstat -ano | findstr :1080
```

Возможные результаты:

- `0.0.0.0:1080 LISTENING` — прокси принимает подключения из сети. Переходите к шагу 3.
- `127.0.0.1:1080 LISTENING` — прокси работает **только на самом ПК** (самый частый случай). Выберите один из двух путей:

  **Вариант А** — перенастроить прокси на слушание `0.0.0.0` в настройках программы-прокси (если это Docker — публиковать порт как `-p 1080:1080`, без префикса `127.0.0.1`).

  **Вариант Б** — перенаправить порт средствами Windows (замените IP на ваш из шага 1):

  ```powershell
  Set-Service iphlpsvc -StartupType Automatic
  Start-Service iphlpsvc
  netsh interface portproxy add v4tov4 listenaddress=192.168.1.50 listenport=1080 connectaddress=127.0.0.1 connectport=1080
  netsh interface portproxy show all
  ```

  Правило сохраняется после перезагрузки. Если DHCP сменит IP компьютера — правило нужно пересоздать с новым адресом. Для стабильности можно закрепить статический IP за ПК в настройках роутера.

- Пустой вывод — прокси не запущен. Сначала запустите его.

### Шаг 3. Откройте порт в брандмауэре Windows

```powershell
netsh advfirewall firewall add rule name="MTProxy LAN" dir=in action=allow protocol=TCP localport=1080
```

> **Важно:** имя правила с пробелом обязательно в кавычках. Без кавычек netsh вернёт ошибку «Указано недопустимое значение» — и в PowerShell, и в cmd.

Альтернатива тем же PowerShell:

```powershell
New-NetFirewallRule -DisplayName "MTProxy LAN" -Direction Inbound -Action Allow -Protocol TCP -LocalPort 1080
```

Ответ `ОК.` / `Правило настроено успешно` означает, что правило создано.

### Шаг 4. Проверьте с компьютера

```powershell
Test-NetConnection 192.168.1.50 -Port 1080
```

Должно быть: `TcpTestSucceeded : True`.

### Шаг 5. Подключитесь с телефона

1. В приложении заполните поля: сервер — IP из шага 1, порт — `1080`, secret — секрет вашего прокси (параметр `secret` в ссылке `tg://proxy...` или в QR-коде из программы-прокси на ПК).
2. Нажмите **«Проверить доступность»** — должно появиться «Прокси доступен».
3. Нажмите **«Подключить Telegram»** и подтвердите включение прокси.

QR-код из приложения можно отсканировать в Telegram: *Настройки → Данные и память → Настройки прокси → Добавить прокси → значок сканера*.

## Если не подключается

- **Телефон в гостевой Wi-Fi сети** либо на роутере включена изоляция клиентов (AP isolation / Guest network) — устройства не видят друг друга. Подключитесь к основной сети или отключите изоляцию.
- **Неверный secret** — Telegram бесконечно показывает «подключение…».
- **IP компьютера изменился** (DHCP) — обновите его в приложении и в правиле portproxy (шаг 2).
- **Задвоенные правила брандмауэра** — удалить: `Remove-NetFirewallRule -DisplayName "MTProxy LAN"`.
- Проверка `Test-NetConnection` с самого ПК не доказывает, что брандмауэр пропустит телефон — финальный тест только кнопкой в приложении.

## Как это работает

Приложение собирает ссылку `tg://proxy?server=<IP>&port=<порт>&secret=<секрет>` и открывает её системным интентом — Telegram сам добавляет и включает прокси. Проверка доступности — обычное TCP-соединение с таймаутом.

## Структура проекта

```
AndroidManifest.xml          — манифест (minSdk 26, targetSdk 35)
src/com/tgproxy/lan/         — вся логика (MainActivity.java)
res/                         — разметка, тема Telegram-dark, векторная иконка
build_apk.sh                 — сборка без Gradle (aapt2/javac/d8/zipalign/apksigner)
libs/                        — zxing-core (скачивается автоматически)
keystore/                    — ключ подписи (не публикуется, создаётся при сборке)
```

## Безопасность

- **Secret — это ключ доступа к вашему прокси.** Не публикуйте его; публичная сборка приложения не содержит никаких предзаполнённых значений (`prefill_*` в `res/values/strings.xml` пусты).
- Приложение запрашивает только разрешение `INTERNET` и никуда не отправляет данные: все значения остаются на устройстве (SharedPreferences).

---

## English

**TG LAN Proxy** is a small Android app that connects Telegram to an MTProto proxy running on your PC in the same LAN. Dark Telegram-style UI, proxy reachability check, QR code, `tg://proxy` link and a built-in step-by-step guide for configuring a Windows PC (ipconfig → netstat → netsh portproxy → firewall rule → connect).

Build without Gradle (JDK 17+, build-tools 35.x, platform android-35):

```bash
BT=/path/to/build-tools/35.0.1 PLATFORM=/path/to/android-35/android.jar bash build_apk.sh
```

The key gotcha this app documents: a proxy listening on `127.0.0.1` is unreachable from the phone — it must listen on `0.0.0.0`, or you add a Windows portproxy rule (`netsh interface portproxy add v4tov4 ...`) and open the port in the firewall (quotes around rule names with spaces are mandatory for netsh).

License: MIT.
