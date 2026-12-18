# Руководство по публикации ByMeVPN в Google Play Console (100% готовность к одобрению)

Данное руководство содержит **исчерпывающие формулировки, тексты и ответы на все опросники Google Play Console**, составленные с учётом актуальных политик Google Play для VPN-приложений (API 34/35, `VpnService` Policy, Foreground Service `specialUse`, Data Safety и Account Deletion).

---

## 📋 1. Основные метаданные страницы приложения в Google Play

### Название приложения (App Name)
- **RU:** `ByMeVPN — быстрый и надежный VPN`
- **EN:** `ByMeVPN — Fast & Secure VPN`

### Краткое описание (Short Description, до 80 символов)
- **RU:** `VPN с выбором серверов, VLESS Reality и настройками подключения.` (79 символов)
- **EN:** `VPN with server choice, VLESS Reality and connection settings.` (70 символов)

### Полное описание (Full Description, до 4000 символов)
```text
ByMeVPN — приложение для подключения к VPN-серверам и управления защищённым сетевым соединением. Доступность и скорость зависят от выбранного сервера, сети и ограничений провайдера.

🚀 ПОЧЕМУ ВЫБИРАЮТ ByMeVPN:

• Серверы в нескольких странах. Скорость зависит от местоположения, маршрута и нагрузки.
• Защищённое соединение: приложение создаёт VPN-туннель средствами Android. VPN не является гарантией полной анонимности.
• Поддержка VLESS Reality. Работа соединения зависит от сети и доступности серверов; обход всех блокировок не гарантируется.
• Вход через email и, если включено на сервере, Google.
• До 5 устройств на одну подписку: защитите свой телефон, планшет, ноутбук, ПК или Smart TV по единой подписке. Управляйте подключенными гаджетами прямо из раздела «Аккаунт».
• Встроенный блокировщик рекламы: фильтрация фишинга, опасных трекеров и назойливой рекламы через безопасный AdGuard DNS.
• Раздельное туннелирование (Split Tunneling): выбирайте, какие приложения (например, банковские клиенты) должны работать напрямую без VPN.
• Надежный Kill Switch: защита от случайной утечки данных при обрыве интернет-соединения.

🎁 ПРОБНЫЙ ДОСТУП — 7 ДНЕЙ ЗА 10 ₽:
Предложение 7 дней за 10 ₽ доступно в прямой Android-сборке через YooKassa. Вариант Google Play нельзя выпускать с этим предложением, пока не реализованы Google Play Billing и серверная проверка покупок.

💳 УДОБНАЯ ОПЛАТА:
Оформляйте подписку любым удобным способом: через СБП (Система быстрых платежей), SberPay, T-Pay или картами МИР, Visa и MasterCard.

Вопросы по приложению: support@bymevpn.com
```

---

## 🛡️ 2. Декларация использования VpnService (Google Play Policy)

В разделе **Политика и согласие (Policy) → Содержимое приложения (App content) → VpnService**:

1. **Какова основная функция вашего приложения?**
   > Выберите: **VPN-приложение (Core VPN functionality)**.
2. **Почему приложению требуется разрешение VpnService?**
   > Текст для поля обоснования:  
   > *«ByMeVPN is a privacy and cybersecurity application whose core functionality is creating an encrypted device-level network tunnel via VpnService. The tunnel encrypts all user internet traffic using VLESS Reality and XTLS protocols to protect users from eavesdropping, cyber attacks on public Wi-Fi networks, and ISP tracking. The app uses Android VpnService to establish a user-requested VPN tunnel. Describe server-side logging, retention and sharing only after they have been verified against production infrastructure.»*
3. **Предоставляет ли приложение явное уведомление (Prominent Disclosure) до запроса разрешения?**
   > Выберите: **Да (Yes)**.  
   > *В ByMeVPN встроен диалог `VpnDisclosureDialog`, отображаемый до вызова системного диалога `VpnService.prepare()`.*
4. **Ссылка на демонстрационное видео (Demo Video URL):**
   > Google Play требует короткое видео (15–30 секунд), показывающее:
   > 1. Открытие главного экрана ByMeVPN.
   > 2. Нажатие на кнопку щита (подключение).
   > 3. Показ уведомления о защите данных (Prominent Disclosure) и системного согласия VPN.
   > 4. Появление активного постоянного уведомления в шторке со статусом подключения.  
   > *Загрузите видео на YouTube со статусом «Доступ по ссылке» (Unlisted) и вставьте ссылку в форму.*

---

## ⚙️ 3. Декларация Foreground Service (Тип `specialUse`)

В разделе **Политика → Декларации типов служб переднего плана (Foreground Service Declarations)**:

1. **Тип службы переднего плана:**
   > Выберите: **Special Use** (`android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE` = `vpn`).
2. **Какую задачу выполняет эта служба?**
   > *«The foreground service runs the persistent encrypted VPN tunnel using VLESS Reality core. It maintains a secure network route for all outgoing and incoming device traffic while the user browses the web or uses other apps.»*
3. **Что произойдет, если система остановит эту службу?**
   > *«If the foreground service is terminated, the VPN tunnel will drop immediately, exposing the user's unencrypted network traffic and real IP address to potential interception on public Wi-Fi networks and causing active downloads and streaming connections to fail.»*

---

## 🔒 4. Безопасность данных (Data Safety Section)

Отвечайте на опросник Data Safety следующим образом:

1. **Собирает или передает ли ваше приложение какие-либо данные о пользователях?**  
   → **Да (Yes)** (только адрес электронной почты для входа).
2. **Шифруются ли все передаваемые данные пользователей при передаче?**  
   → **Да (Yes)** (все сетевые соединения защищены HTTPS и TLS 1.3 / XTLS).
3. **Предоставляете ли вы пользователям возможность запросить удаление их данных?**  
   → **Да (Yes)** (внутри приложения кнопка в «Аккаунте» и через веб-сайт).
4. **Укажите ссылку, по которой пользователи могут запросить удаление аккаунта:**  
   → `https://bymevpn.com/delete-account` (или страница на GitHub Pages с файлом `docs/delete-account.html`).
5. **Категории собираемых данных:**
   - **Учетные данные (User info):**
     - *Email address / Google Account ID*:
       - Сбор: **Да**.
       - Передача третьим лицам: **Нет**.
       - Цель: **Управление учетной записью (Account management)**.
       - Обязательно ли предоставление: **Да** (для работы подписки).
   - **История браузера и сетевая активность (Web browsing, Network info):**
     - *История посещений (Browsing history)*: **НЕТ (Not collected)**.
     - *Сетевой трафик / пакеты*: **НЕТ (Not collected)**.
     - *IP-адреса*: **НЕТ (Not collected)**.
   - **Финансовые данные (Financial info):**
     - *Номера банковских карт*: **НЕТ (Not collected)** (все платежи обрабатываются напрямую шлюзом ЮKassa).

---

## 🌐 5. Ссылки на документы (Политика и Удаление данных)

- **Политика конфиденциальности (Privacy Policy URL):**  
  `https://bymevpn.com/privacy`  
  *(Исходный HTML-файл готов в репозитории: `docs/privacy-policy.html`)*
- **Запрос на удаление аккаунта (Account Deletion URL):**  
  `https://bymevpn.com/delete-account`  
  *(Исходный HTML-файл готов в репозитории: `docs/delete-account.html`)*

> 💡 **Как бесплатно опубликовать страницы за 1 минуту через GitHub Pages:**
> 1. В репозитории `https://github.com/Brof14/ByMeVPN-app` перейдите в **Settings → Pages**.
> 2. В поле **Branch** выберите `main`, в поле папки выберите `/docs` и нажмите **Save**.
> 3. Ссылки станут доступны по адресам вида:  
>    `https://brof14.github.io/ByMeVPN-app/privacy-policy.html`  
>    `https://brof14.github.io/ByMeVPN-app/delete-account.html`  
>    Их можно сразу указывать в Google Play Console!

---

## 📦 6. Как скачать файл для Google Play Console

После сборки на GitHub Actions:
1. Перейдите во вкладку **Actions** в репозитории `Brof14/ByMeVPN-app`.
2. Откройте последний успешный запуск workflow **Build Android Release & Debug**.
3. В секции **Artifacts** скачайте:
   - **`ByMeVPN-googleplay-bundle`** — архив с файлом `app-release.aab`. Именно этот файл загружается в Google Play Console при создании релиза!
   - **`ByMeVPN-upload-keystore`** — резервная копия файла ключа подписи `bymevpn-upload.jks`. Сохраните его в надёжном месте.
