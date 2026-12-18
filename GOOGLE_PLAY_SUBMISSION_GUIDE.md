# Черновик подготовки ByMeVPN к публикации в Google Play

Это рабочий чек-лист, а не гарантия одобрения и не готовые ответы для копирования в Play Console. Сведения о сборе данных, шифровании, VPN-маршрутизации, получателях и сроках хранения необходимо подтвердить по фактическому production backend, инфраструктуре и release variant. До этих проверок нельзя отмечать Data Safety как окончательно заполненную.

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
• Тарифы на 2, 5 или 10 устройств. Управляйте подключёнными устройствами прямо из раздела «Аккаунт».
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

**Не переносите ответы ниже в Play Console без технической сверки.** По исходникам приложения нельзя определить полный состав серверных журналов, сетевых метаданных, платёжных и диагностических событий. Нельзя автоматически утверждать, что собирается «только email», что IP-адреса нигде не сохраняются или что все пользовательские данные шифруются одинаковым способом.

Перед заполнением Data Safety:

1. Проверьте фактический release variant и его зависимости: Android SDK, analytics/ crash SDK, OAuth, payment provider, DNS/ad-blocking, VPN core и библиотеки обновления.
2. Проверьте production API, reverse proxy, VPN-ноды, панель управления, платёжные callbacks, SMTP и логи мониторинга. Зафиксируйте, какие поля записываются, зачем, кому передаются, где хранятся и когда удаляются.
3. Разделите данные, которые обрабатываются только на устройстве, данные, передаваемые ByMeVPN, и данные, передаваемые сторонним поставщикам — Google, YooKassa, инфраструктурным и диагностическим провайдерам.
4. Для каждой категории Data Safety укажите только подтверждённое поведение: сбор, передачу, необязательность, цель, шифрование при передаче и возможность удаления.
5. Проверьте, что политика конфиденциальности опубликована по постоянному URL, описывает именно опубликованный variant и соответствует фактическому поведению.

### Вопросы, которые нельзя закрывать предположениями

- **Собирает ли приложение или сервис данные?** Сверьте email/идентификаторы аккаунта, данные устройств, диагностические события, IP и сетевые метаданные, журналы авторизации, подключения и платежей.
- **Шифруются ли данные при передаче?** Проверьте каждый канал и endpoint отдельно. Наличие HTTPS у API не доказывает автоматически одинаковое шифрование всех сетевых потоков и интеграций.
- **Передаются ли данные третьим лицам?** Проверьте Google Sign-In, YooKassa, SMTP, хостинг, DNS/ad-blocking, аналитику, crash reporting и администрирование.
- **Удаляются ли данные по запросу?** Проверьте фактическую реализацию удаления аккаунта и связанные записи у всех обработчиков; определите исключения для финансовых и обязательных к хранению записей.
- **Собираются ли browsing history или network traffic?** Не делайте вывод только по Android-коду. Проверьте настройки Xray/панели, прокси, reverse proxy, firewall, DNS, access/error logs и сроки ротации на всех production-узлах.

### Минимальный пакет подтверждений перед отправкой

- Список SDK и разрешений из итогового merged manifest именно Play-сборки.
- Схема потоков данных от устройства к API, VPN-нодам, DNS и поставщикам оплаты.
- Конфигурации логирования и retention по каждому production-компоненту.
- Подтверждённая процедура удаления аккаунта и опубликованная политика.
- Заполненная Data Safety declaration, сверенная разработчиком с техническими данными.
- Проверенная запись VPN disclosure и демонстрационное видео реального приложения.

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
