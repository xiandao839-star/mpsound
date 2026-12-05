# Báo cáo Kiểm toán Bảo mật Tĩnh & Phân tích Kiến trúc APK: `Equalizer_v6.3.5.8.apk`

> **Phạm vi & Phương pháp:** Kiểm toán tĩnh hoàn toàn (tuyệt đối **không** cài đặt hay thực thi APK) trên môi trường Linux cô lập.
> **Vị trí tệp phân tích:** `/home/antigravity/xiandao839-star/mpsound/Equalizer_v6.3.5.8.apk` *(ghi chú: tệp nằm tại thư mục gốc repository, không nằm trong `sample/`)*.

---

## 1. Thông tin cơ bản & Quá trình dịch ngược

### 1.1. Metadata tệp APK
| Thuộc tính | Giá trị |
|---|---|
| **Tên tệp** | `Equalizer_v6.3.5.8.apk` |
| **Kích thước** | `16,086,327` bytes (~15.34 MiB) |
| **SHA-256** | `7169671660686c7eb1f406612930f4c4c49f8b9b1ce3d03978f3c262f911faca` |
| **Package Name** | `com.jazibkhan.equalizer` (**Flat Equalizer**, phát hành qua ZipoApps / BeatBlendLabs) |
| **Version** | `6.3.5.8` (`versionCode = 355`) |
| **SDK Targets** | `minSdkVersion = 26` (Android 8.0), `targetSdkVersion = 35` (Android 15), `compileSdkVersion = 35` |
| **Số tệp DEX** | 5 tệp (`classes.dex` 9.5MB, `classes2.dex` 8.3MB, `classes3.dex` 9.1MB, `classes4.dex` 2.2MB, `classes5.dex` 17KB) |
| **Thư viện Native (`.so`)** | 3 thư viện (`arm64-v8a` & `armeabi-v7a`) — đều thuộc thư viện bên thứ 3, không có DSP native |

### 1.2. Công cụ cài đặt & đầu ra dịch ngược
- **Công cụ đã sử dụng:** `jadx 1.5.7` CLI, `apktool 2.7.0`, `aapt` / `aapt2` (Android SDK Build-Tools `35.0.0`), `apksigner`, `keytool`, `ripgrep`.
- **Thư mục đầu ra dịch ngược:**
  - Mã nguồn Java/Kotlin dịch ngược (19,651 lớp): `analysis_out/apk_src/`
  - `AndroidManifest.xml` & tài nguyên XML giải mã bởi `apktool`: `analysis_out/apktool_res/`
  - Dịch ngược riêng tệp `classes5.dex`: `analysis_out/classes5_src/`

---

## 2. Đánh giá Packer, Obfuscation & Tính toàn vẹn chữ ký

### 2.1. Packer & Obfuscation
- **KHÔNG bị bọc packer/bảo vệ chống dịch ngược thương mại:** Không phát hiện dấu hiệu của 360 Jiagu, Tencent Legu, Bangcle/SecNeo, Ijiami, hay DexGuard. Toàn bộ 5 tệp `.dex` đều là chuẩn Dalvik bytecode có thể dịch ngược thẳng ra mã Java/Kotlin.
- **Mức độ Obfuscation:** Chỉ áp dụng **R8/ProGuard tiêu chuẩn** của Android Gradle Plugin (rút gọn tên gói/lớp/biến không được giữ trong `proguard-rules`, ví dụ `ye/C15045m0`, `kf/C9110a`, `df/C4870b`). Toàn bộ chuỗi ký tự, tên các thành phần khai báo trong Manifest, Kotlin `@Metadata`, schema Room DB và logic xử lý âm thanh đều dịch ngược **sạch và dễ đọc**.

### 2.2. CẢNH BÁO TÍNH TOÀN VẸN: APK đã bị sửa đổi (Modded / Repackaged)
Phân tích chữ ký số và dấu thời gian (timestamp) trong tệp ZIP phát hiện **APK này KHÔNG phải bản gốc từ Google Play**:

1. **Ký bằng khóa công khai AOSP `testkey`:**
   - Chứng chỉ ký (`META-INF/ANDROID.RSA`, APK Signature Scheme v2 & v3):
     - `DN`: `EMAILADDRESS=android@android.com, CN=Android, OU=Android, O=Android, L=Mountain View, ST=California, C=US`
     - `SHA-1`: `61:ED:37:7E:85:D3:86:A8:DF:EE:6B:86:4B:D8:5B:0B:FA:A5:AF:81`
     - `SHA-256`: `A4:0D:A8:0A:59:D1:70:CA:A9:50:CF:15:C1:8C:45:4D:47:A3:9B:26:98:9D:8B:64:0E:CD:74:5B:A7:1B:F5:DC`
     - Thuật toán: `SHA1withRSA` (yếu, là khóa mặc định công khai trong AOSP thường dùng bởi các công cụ mod APK).
2. **Dấu vết sửa đổi DEX (Timestamp lệch nhau):**
   - Phần lớn tệp gốc trong APK có timestamp `2026-07-08 16:00`.
   - 5 tệp bị ghi đè/thêm mới vào ngày `2026-10-31 15:46`: `classes2.dex`, `classes5.dex`, `META-INF/MANIFEST.MF`, `META-INF/ANDROID.SF`, `META-INF/ANDROID.RSA`.
3. **Mã nguồn bị chèn & vá (Patch) cụ thể:**
   - **`classes5.dex` (chèn mới — 17 KB):** Chứa 2 gói `bin.mt.signature.listapks` (dựa trên `https://github.com/L-JINBIN/ApkSignatureKillerEx`) và `org.lsposed.hiddenapibypass`.
     - Trong khối `static { ... }`, `listapks` gọi `killPM("com.jazibkhan.equalizer", "<Base64 cert Google Play gốc>")` để thay thế `PackageInfo.CREATOR` và xóa cache `PackageManager.sPackageInfoCache`, giả mạo chữ ký gốc của Google Play App Signing.
     - Ngoài ra có gọi `killOpen()` thử `System.loadLibrary("SignatureKiller")` nhưng không đóng gói kèm `libSignatureKiller.so` hay `assets/SignatureKiller/origin.apk`, nên nhánh này tự bỏ qua im lặng.
   - **`classes2.dex` (bị chỉnh sửa):** Lớp `com.jazibkhan.equalizer.MyApplication` bị đổi kế thừa từ `android.app.Application` (vẫn còn ghi nhận trong `@Metadata`) sang `extends bin.mt.signature.listapks` để kích hoạt hook chữ ký ngay khi nạp lớp.
   - **`classes3.dex` (bị vá Pro):** Hàm kiểm tra mua gói Pro `com.zipoapps.premiumhelper.C4455c.m9375i()` bị sửa để bỏ qua kết quả `has_active_purchase` và luôn trả về `true`:
     ```java
     public final boolean m9375i() {
         this.f12600a.getBoolean("has_active_purchase", false);
         return true;
     }
     ```

> **Kết luận về phần mã chèn thêm:** Mã trong `classes5.dex` là công cụ **bẻ khóa chữ ký (Signature Killer)** để phục vụ crack Pro, **không phát hiện backdoor, C2 hay trojan đánh cắp dữ liệu mới được chèn vào**. Tuy nhiên, do tệp không có chữ ký chính chủ (dùng `testkey` công khai ai cũng có thể ký giả mạo), **không nên cài đặt trên thiết bị cá nhân chứa dữ liệu quan trọng**.

---

## 3. Kiểm toán Mã độc & Quyền riêng tư

### 3.1. Toàn bộ `<uses-permission>` trong `AndroidManifest.xml` (22 quyền)

| # | Quyền (`<uses-permission>`) | Mức độ / Đánh giá đối với ứng dụng Equalizer | Ghi chú sử dụng thực tế |
|---|---|---|---|
| 1 | `android.permission.MODIFY_AUDIO_SETTINGS` | **Hợp lệ (Bắt buộc)** | Điều khiển `AudioEffect`, `DynamicsProcessing`, `AudioManager` |
| 2 | `android.permission.FOREGROUND_SERVICE` | **Hợp lệ (Bắt buộc)** | Duy trì `MainForegroundService` xử lý âm thanh nền |
| 3 | `android.permission.FOREGROUND_SERVICE_SPECIAL_USE` | **Hợp lệ (Android 14+)** | Loại FGS (`0x40000000`) cho Equalizer nền |
| 4 | `android.permission.POST_NOTIFICATIONS` | **Hợp lệ (Android 13+)** | Hiển thị thông báo trạng thái EQ / phát hiện trình phát nhạc |
| 5 | `android.permission.RECEIVE_BOOT_COMPLETED` | **Chấp nhận được (Tùy chọn)** | Thông báo/khởi động lại EQ sau khi khởi động lại máy |
| 6 | `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | **Chấp nhận được (Cần lưu ý)** | Xin tắt tối ưu hóa pin để OS không kill service EQ |
| 7 | `android.permission.WAKE_LOCK` | **Chấp nhận được (SDK + WorkManager)** | Giữ tiến trình WorkManager / Firebase / Ads |
| 8 | `android.permission.VIBRATE` | **Ít cần thiết** | Rung phản hồi UI / thông báo |
| 9 | `android.permission.READ_EXTERNAL_STORAGE` (`maxSdk=32`) | **Dư thừa (Cũ)** | Backup/Restore file profile cũ; bản sạch nên dùng SAF |
| 10 | `android.permission.WRITE_EXTERNAL_STORAGE` (`maxSdk=29`) | **Dư thừa (Cũ)** | Backup/Restore file profile trên Android ≤ 10 |
| 11 | `android.permission.INTERNET` | **BẤT THƯỜNG (với EQ offline)** | Dùng cho 7+ SDK quảng cáo/tracking + share profile lên AWS |
| 12 | `android.permission.ACCESS_NETWORK_STATE` | **BẤT THƯỜNG (với EQ offline)** | Kiểm tra mạng cho Ads & Analytics |
| 13 | `android.permission.ACCESS_WIFI_STATE` | **BẤT THƯỜNG (với EQ offline)** | Thu thập tín hiệu mạng cho Ads / Attribution (Yandex, AppLovin, Singular) |
| 14 | `com.google.android.gms.permission.AD_ID` | **BẤT THƯỜNG (Tracking)** | Đọc Google Advertising ID |
| 15 | `android.permission.ACCESS_ADSERVICES_AD_ID` | **BẤT THƯỜNG (Tracking)** | Privacy Sandbox Ad ID |
| 16 | `android.permission.ACCESS_ADSERVICES_ATTRIBUTION` | **BẤT THƯỜNG (Tracking)** | Privacy Sandbox Attribution |
| 17 | `android.permission.ACCESS_ADSERVICES_TOPICS` | **BẤT THƯỜNG (Tracking)** | Privacy Sandbox Topics API |
| 18 | `BIND_GET_INSTALL_REFERRER_SERVICE` | **BẤT THƯỜNG (Lỗi manifest / Tracking)** | Khai báo thiếu prefix package (trùng ý định với quyền #19) |
| 19 | `com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE` | **BẤT THƯỜNG (Tracking)** | Theo dõi nguồn cài đặt (Singular / Firebase / ZipoApps) |
| 20 | `com.android.vending.BILLING` | **Thương mại (IAP)** | Google Play Billing v7.0.0 |
| 21 | `com.android.vending.CHECK_LICENSE` | **Thương mại (LVL)** | Kiểm tra bản quyền Play Store |
| 22 | `com.google.android.c2dm.permission.RECEIVE` | **BẤT THƯỜNG (Push Marketing)** | Nhận Firebase Cloud Messaging (silent push trạng thái thuê bao) |

*(Ngoài ra còn 1 quyền chữ ký nội bộ tự sinh bởi AndroidX: `com.jazibkhan.equalizer.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.)*

**Kiểm tra khối `<queries>`:** Khai báo truy vấn 28 gói ứng dụng nghe nhạc phổ biến (Spotify, YouTube Music, Samsung Music, Yandex Music, VLC, AIMP, Apple Music, Deezer, Retro Music...), 2 app cùng nhà phát triển (`com.jazibkhan.noiseuncanceller`, `io.japp.blackscreen`, `com.zipoapps.testykal`), `com.facebook.katana`, `com.instagram.android`, và các intent `SEND`, `VIEW https`, `CustomTabs`, `INSERT calendar event`, `VIEW sms`, `DIAL tel:` (chủ yếu do Ad SDKs merge vào manifest).

### 3.2. Toàn bộ `<service>` trong `AndroidManifest.xml` (16 services)

| Service | `exported` | Nhóm | Phân tích |
|---|---|---|---|
| `com.jazibkhan.equalizer.services.MainForegroundService` | `false` | **Lõi Equalizer** | Foreground Service (`specialUse` `0x40000000`) quản lý toàn bộ AudioEffect & theo dõi thiết bị đầu ra (BT/Headphones/Speaker) |
| `com.jazibkhan.equalizer.services.SessionChangeService` | `false` (`BIND_JOB_SERVICE`) | **Lõi Equalizer** | JobIntentService xử lý mở/đóng audio session trên Android < 12 (API < 31) |
| `androidx.work.impl.foreground.SystemForegroundService` | `false` | AndroidX WorkManager | Hỗ trợ `SessionChangeWorker` (FGS `specialUse`) |
| `androidx.work.impl.background.systemalarm.SystemAlarmService` | `false` | AndroidX WorkManager | Lập lịch worker dự phòng |
| `androidx.work.impl.background.systemjob.SystemJobService` | `true` (`BIND_JOB_SERVICE`) | AndroidX WorkManager | Chuẩn AndroidX (bảo vệ bằng quyền hệ thống) |
| `androidx.work.multiprocess.RemoteWorkManagerService` | `false` | AndroidX WorkManager | Hỗ trợ multiprocess |
| `androidx.room.MultiInstanceInvalidationService` | `false` | AndroidX Room | Đồng bộ Room DB |
| `androidx.appcompat.app.AppLocalesMetadataHolderService` | `false` (`enabled=false`) | AndroidX AppCompat | Lưu cấu hình ngôn ngữ trong app |
| `com.zipoapps.premiumhelper.util.PHMessagingService` | `false` | **ZipoApps SDK** | Xử lý Firebase Messaging (`NOTIFICATION_TYPE_HOLD/RECOVERED/CANCELLED`) & đăng ký token lên `TotoRegisterWorker` |
| `com.google.android.gms.ads.AdService` | `false` | **AdMob SDK** | Dịch vụ quảng cáo Google |
| `com.applovin.impl.adview.activity.FullscreenAdService` | `false` (`stopWithTask=false`) | **AppLovin MAX** | Dịch vụ quảng cáo toàn màn hình |
| `io.appmetrica.analytics.internal.AppMetricaService` | `false` | **Yandex AppMetrica** | Dịch vụ thu thập telemetry chạy ngầm (scheme `appmetrica://`) |
| `com.google.firebase.components.ComponentDiscoveryService` | `false` | **Firebase** | Khám phá các module Analytics, Crashlytics, RemoteConfig, Messaging, Sessions |
| `com.google.firebase.messaging.FirebaseMessagingService` | `false` | **Firebase** | FCM nội bộ |
| `com.google.firebase.sessions.SessionLifecycleService` | `false` (`enabled=false`) | **Firebase** | Phiên Firebase |
| `com.google.android.gms.measurement.AppMeasurementService` / `AppMeasurementJobService` | `false` | **Google Analytics** | Đo lường sự kiện người dùng |
| `com.google.android.gms.auth.api.signin.RevocationBoundService` | `true` (có permission Google) | Google Sign-In | Thu hồi đăng nhập Google |
| `com.google.android.datatransport.runtime.*` (2 services) | `false` | Google DataTransport | Gửi batch telemetry/crash |

### 3.3. Toàn bộ `<receiver>` trong `AndroidManifest.xml` (12 receivers)

| Receiver | `exported` | Trigger / Action | Đánh giá bảo mật |
|---|---|---|---|
| `com.jazibkhan.equalizer.receivers.BootCompleteReceiver` | `true` | `BOOT_COMPLETED` | **Hợp lệ:** Gọi `SessionChangeWorker` nhắc bật lại EQ sau khi khởi động lại máy |
| `com.jazibkhan.equalizer.receivers.SessionReceiver` | `true` | `OPEN_AUDIO_EFFECT_CONTROL_SESSION`, `CLOSE_AUDIO_EFFECT_CONTROL_SESSION` | **Hợp lệ (Cốt lõi):** Nhận `sessionId` và `packageName` từ các app nghe nhạc |
| `com.zipoapps.premiumhelper.util.ConsumeAllReceiver` | **`true` (KHÔNG có permission!)** | `com.zipoapps.premiumhelper.CONSUME_ALL` | **BẤT THƯỜNG / LỖ HỔNG THIẾT KẾ:** Exported receiver phục vụ QA/debug bị bỏ quên trong bản release — bất kỳ app nào khác trên máy có thể gửi broadcast làm tiêu thụ (consume) các gói mua hàng IAP |
| `com.zipoapps.premiumhelper.util.ChooserReceiver` | `false` | Share chooser callback | Bình thường |
| `com.google.firebase.iid.FirebaseInstanceIdReceiver` | `true` (`c2dm.permission.SEND`) | `c2dm.intent.RECEIVE` | Chuẩn FCM |
| `com.google.android.gms.measurement.AppMeasurementReceiver` | `false` | Google Analytics | Telemetry |
| `androidx.work.impl.*` (6 receivers) | `false` (trừ `DiagnosticsReceiver` yêu cầu `DUMP`) | Pin, sạc, mạng, bộ nhớ, boot, đổi giờ | Chuẩn AndroidX WorkManager |
| `androidx.profileinstaller.ProfileInstallReceiver` | `true` (`DUMP`) | Baseline profile install | Chuẩn AndroidX |
| `com.google.android.datatransport.*AlarmManagerSchedulerBroadcastReceiver` | `false` | Transport scheduling | Chuẩn Google |

*(Lưu ý thêm: ContentProvider `io.appmetrica.analytics.internal.PreloadInfoContentProvider` đặt `exported="true"` theo thiết kế của AppMetrica SDK.)*

### 3.4. Quét mã nguồn, `assets/`, `lib/` tìm hành vi nguy hiểm & tên miền

#### A. Hành vi nhạy cảm (Nạp mã động, Thực thi lệnh, Quyền riêng tư)
| Hạng mục kiểm tra | Kết quả quét toàn bộ mã nguồn |
|---|---|
| **Đọc Danh bạ / SMS / Cuộc gọi / Vị trí / Camera / Micro** | **SẠCH (0 kết quả)** — Không có `ContactsContract`, `SmsManager`, `Telephony.Sms`, `AudioRecord`, `MediaRecorder`, `LocationManager`, `Camera`. |
| **Đọc định danh phần cứng (`IMEI`, `IMSI`, `MAC`, `Serial`)** | **SẠCH trong code app** — Chỉ dùng `AdvertisingIdClient` (GAID) trong các SDK quảng cáo/attribution. |
| **AccessibilityService / DeviceAdmin / Overlay (`SYSTEM_ALERT_WINDOW`)** | **SẠCH** — Không khai báo quyền hay service; chỉ có 1 dòng kiểm tra tĩnh trong `C4459e.java` của PremiumHelper. |
| **Nạp mã động (`DexClassLoader`, `InMemoryDexClassLoader`)** | **Không có trong code app hoặc bản mod.** Chỉ xuất hiện bên trong SDK chuẩn của Google Ads (`com.google.android.gms.internal.ads`) và Meta Audience Network (`DynamicLoaderFactory`). |
| **Thực thi lệnh shell (`Runtime.exec`, `ProcessBuilder`)** | **1 vị trí duy nhất** tại `tj/C12647b.java` (`PhLogsHelper.kt` của ZipoApps): chạy `Runtime.getRuntime().exec("logcat -f <filesDir>/ph_logs/log_....txt")` để xuất log gỡ lỗi nội bộ khi bật chế độ Secret Settings. Không thực thi lệnh độc hại. |
| **Thư viện native (`lib/*.so`)** | Chỉ gồm 3 tệp `.so` chuẩn (`libandroidx.graphics.path.so`, `libapplovin-native-crash-reporter.so`, `libdatastore_shared_counter.so`). **Không có mã độc native, không có `.so` của packer, không có engine DSP C++ riêng.** |
| **Thư mục `assets/`** | Chỉ gồm `dexopt/baseline.prof*`, 3 hoạt ảnh Lottie (`growth_ps_test_animation_1..3.json`), `info.txt` (Singular SDK v12.8.0), và `org/threeten/bp/TZDB.dat` (múi giờ). **Không chứa APK/DEX/payload ẩn.** |

#### B. Tên miền, URL & Rủi ro rò rỉ dữ liệu
- **Không phát hiện địa chỉ IP cứng (hardcoded raw IP) đáng ngờ** trong mã ứng dụng.
- **Các endpoint của ứng dụng & nhà phát triển (ZipoApps / BeatBlendLabs):**
  1. `https://k7dbmkqmme.execute-api.ap-south-1.amazonaws.com/prod/v1/` (`com/jazibkhan/equalizer/C3801a.java`, `bf/InterfaceC1571a.java`): API chia sẻ/nhập cấu hình EQ (`create-profile-link`, `get-profile-data`) liên kết với deep link `https://eq.japp.io`. **Lưu ý bảo mật:** chứa khóa API nhúng cứng `X-Api-Key: d8be6b52-0314-46e3-8401-e4f99ca2657c` trong `bf/C1576f.java`.
  2. `https://config.toto.zipoapps.com/` & `https://staging.config.toto.zipoapps.com/` (`TotoServiceConfig.java`): Cấu hình từ xa & quản lý paywall/thuê bao của ZipoApps.
  3. `https://rounds-flat-equalizer.sgp1.cdn.digitaloceanspaces.com/wiki/user-guide.html#profiles`: Trang hướng dẫn sử dụng trên DigitalOcean Spaces.
  4. `https://api.ipify.org` & `https://www.googleadservices.com/` (`com/zipoapps/premiumhelper/attribution/C4453a.java`): **Đáng chú ý về quyền riêng tư** — chủ động gọi `api.ipify.org` lấy địa chỉ IP công cộng của người dùng để gửi kèm sự kiện attribution quảng cáo lên Google Ad Services.
  5. `https://beatblendlabs.com/flatequalizer/privacy` & `/terms`: Chính sách bảo mật & điều khoản.
- **Hệ sinh thái Tracking & Quảng cáo nhúng nặng (7+ SDK bên thứ 3):**
  - **AppLovin MAX** (`*.applovin.com`, `*.applvn.com`, `applovin.sdk.key` trong Manifest + native crash reporter `.so`)
  - **Google AdMob / DoubleClick** (`googleads.g.doubleclick.net`, `pagead2.googlesyndication.com`)
  - **Yandex Mobile Ads & AppMetrica (Nga)** (`startup.mobile.yandex.net`, `appmetrica.io`, `yandex.ru`)
  - **Meta (Facebook) Audience Network** (`com.facebook.ads`)
  - **Vungle / Liftoff** (`*.ads.vungle.com`)
  - **Singular Attribution** (`sdk-api-v1.singular.net`, `exceptions.singular.net`)
  - **Firebase Suite** (Analytics, Crashlytics, Remote Config, Installations, Cloud Messaging)
- **URL trong mã chèn thêm (`classes5.dex`):** `https://github.com/L-JINBIN/ApkSignatureKillerEx` (chỉ là chuỗi hằng tham chiếu, không gọi mạng).

---

## 4. Phân tích Kiến trúc Equalizer (Tham chiếu thiết kế 2 bản sạch Android + Windows)

### 4.1. Cơ chế xử lý âm thanh (Audio Engine)

Ứng dụng **KHÔNG dùng thư viện C++ native (`.so`) hay tự viết bộ lọc Biquad**. Toàn bộ pipeline DSP sử dụng **100% Android `android.media.audiofx` chuẩn** do hệ điều hành cung cấp, được đóng gói tập trung trong lớp `JEffectsContainer` (`ye/C15045m0.java`) và điều phối bởi `MainForegroundService`.

Ứng dụng sử dụng **kiến trúc 2 chế độ (Dual-Engine)**:

```
                       ┌─────────────────────────────────────────────┐
                       │     SessionReceiver / MainActivity          │
                       │ (OPEN/CLOSE_AUDIO_EFFECT_CONTROL_SESSION)   │
                       └────────────────────┬────────────────────────┘
                                            ▼
                       ┌─────────────────────────────────────────────┐
                       │     MainForegroundService (FGS specialUse)  │
                       │  • Quản lý sessionId (App hoặc 0=GlobalMix) │
                       │  • Theo dõi Output Device (BT/Headphone/Spk)│
                       │  • Tự động áp Profile theo thiết bị (Room)  │
                       └────────────────────┬────────────────────────┘
                                            │
              ┌─────────────────────────────┴─────────────────────────────┐
              ▼ (Android 9+ / API >= 28 & Legacy=OFF)                     ▼ (API < 28 hoặc Legacy=ON)
┌───────────────────────────────────────────────┐           ┌──────────────────────────────────────┐
│      android.media.audiofx.DynamicsProcessing │           │      Android Legacy AudioEffect      │
│  variant = VARIANT_FAVOR_FREQUENCY_RESOLUTION │           │  • Equalizer (5 bands, mB)           │
│  channelCount = 1 (hoặc 2 nếu bật Balance)    │           │  • BassBoost (0..1000)               │
│  preferredFrameDuration = 10 ms (tùy chỉnh)   │           │  • LoudnessEnhancer (0..10000 mB)    │
│  ┌─────────────────────────────────────────┐  │           └──────────────────┬───────────────────┘
│  │ Stage 1: Pre-EQ (1 band)  -> Bass Boost │  │                              │
│  │   cutoff = 80 Hz (10..150 Hz)           │  │                              │
│  │   gain   = 0..15 dB (max 5..30 dB)      │  │                              │
│  ├─────────────────────────────────────────┤  │                              │
│  │ Stage 2: MBC              -> TẮT (0)    │  │                              │
│  ├─────────────────────────────────────────┤  │                              │
│  │ Stage 3: Post-EQ (5/10b)  -> Graphic EQ │  │                              │
│  │   gain   = -15.0 .. +15.0 dB            │  │                              │
│  ├─────────────────────────────────────────┤  │                              │
│  │ Stage 4: Limiter          -> Loudness + │  │                              │
│  │   Channel Balance (L/R -20..0 dB) +     │  │                              │
│  │   Chống clipping (postGain 0..20/30 dB) │  │                              │
│  └─────────────────────────────────────────┘  │                              │
└───────────────────────┬───────────────────────┘                              │
                        └──────────────────────┬───────────────────────────────┘
                                               ▼ (Áp dụng song song cho cả 2 chế độ)
                        ┌──────────────────────────────────────────────────────┐
                        │  • Virtualizer (0..1000, force BINAURAL sau 400 ms;  │
                        │    tự bỏ qua trên sessionId=0 từ Android 14/API 34)  │
                        │  • PresetReverb (6 mức: None .. Large hall)          │
                        └──────────────────────────────────────────────────────┘
```

#### Chi tiết kỹ thuật quan trọng từ mã nguồn (`ye/C15045m0.java`, `ye/C15063z.java`, `MainForegroundService.java`):
1. **Khởi tạo `DynamicsProcessing`:**
   - `DynamicsProcessing.Config.Builder(variant=0, channelCount=1|2, preEqInUse=true, preEqBandCount=1, mbcInUse=false, mbcBandCount=0, postEqInUse=true, postEqBandCount=5|10, limiterInUse=true)`
   - Priority = `Integer.MAX_VALUE` để giành quyền ưu tiên cao nhất trên audio session.
   - `preferredFrameDuration` mặc định `10 ms` (cho phép người dùng tăng lên trong Settings nếu gặp audio clipping).
   - **Mẹo kỹ thuật thực tế trong app:** Khi gán tần số cắt cho Post-EQ 10-band, band 3 (`125 Hz`) được đẩy nhẹ lên `145 Hz` (`145000 / 1000.0f`) để tránh chồng lấn pha/dải quá sát với Pre-EQ Bass Boost (mặc định `80 Hz`, tối đa `150 Hz`).
2. **Công thức quy đổi các hiệu ứng trong `DynamicsProcessing`:**
   - **Graphic EQ (Post-EQ):** Thanh trượt lưu giá trị theo **millibel** (`-1500 .. +1500 mB`, độ rộng `3000`), đổi sang dB bằng `millibels / 100` (`-15.0 .. +15.0 dB`).
   - **Bass Boost (Pre-EQ band 0):** Thanh trượt `level ∈ [0, 1000]` → `gain_dB = (bassBoostMaxGain * level) / 1000.0f` (mặc định `bassBoostMaxGain = 15 dB`, `cutoff = 80 Hz`).
   - **Loudness Enhancer (Limiter `postGain`):** Thanh trượt `level ∈ [0, 10000]` → `postGain_dB = (loudnessMaxGain * level) / 10000` (mặc định `loudnessMaxGain = 20 dB`). Dùng Limiter giúp tăng độ lớn tổng thể mà hạn chế méo tiếng (clipping) tốt hơn `LoudnessEnhancer` cũ.
   - **Channel Balance L/R (Limiter theo từng kênh, chỉ chạy khi `channelCount = 2`):** Thanh trượt `bal ∈ [-1.0, +1.0]`:
     - Nếu `bal > 0` (nghiêng Phải): giảm kênh Trái (`ch 0`) đi `-(20 * bal)` dB, giữ kênh Phải (`ch 1`) = `0 dB` (cộng thêm `postGain` của Loudness nếu đang bật).
     - Nếu `bal < 0` (nghiêng Trái): giảm kênh Phải (`ch 1`) đi `+(20 * bal)` dB, giữ kênh Trái (`ch 0`) = `0 dB`.
3. **Cơ chế gắn `audioSessionId` (Per-App vs Global Mix):**
   - Lắng nghe sự kiện hệ thống `OPEN_AUDIO_EFFECT_CONTROL_SESSION` và `CLOSE_AUDIO_EFFECT_CONTROL_SESSION` từ các trình phát nhạc qua `SessionReceiver`.
   - Trên Android < 12 (API < 31): xử lý qua `SessionChangeService` (`JobIntentService`).
   - Trên Android ≥ 12 (API ≥ 31): đẩy qua `SessionChangeWorker` (`WorkManager`) để tránh giới hạn background service.
   - Hỗ trợ **3 chế độ gắn session**:
     - **Mặc định (Auto Hybrid):** Gắn trực tiếp vào `sessionId` của app nhạc đang phát (ví dụ Spotify, Poweramp); khi app đóng session hoặc không phát hiện app (như YouTube), tự động fallback sang **Global Mix (`sessionId = 0`)**.
     - **Always Global Mix (`always_global`):** Bỏ qua session của từng app, luôn gắn vào `sessionId = 0`.
     - **Only Music Players (`only_music_player`):** Chỉ kích hoạt khi có `sessionId > 0`; nếu `sessionId == 0` sẽ tự tắt hiệu ứng và dừng service.
4. **Tự động chuyển Profile theo thiết bị âm thanh (`MainForegroundService.C3807f`):**
   - Dùng `androidx.mediarouter.media.MediaRouter` (theo dõi `LIVE_AUDIO`) kết hợp `AudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)` (kiểm tra các type `WIRED_HEADSET=3`, `WIRED_HEADPHONES=4`, `LINE_ANALOG=5`, `USB_DEVICE=11`, `USB_HEADSET=22`) để phân biệt 3 loại đầu ra: `SPEAKER`, `HEADPHONES`, và `BLUETOOTH` (phân biệt theo tên từng thiết bị Bluetooth cụ thể).
   - Khi đổi thiết bị (debounce 1000 ms), tra cứu bảng `auto_apply_config` trong Room DB và tự động áp preset tương ứng.

---

### 4.2. Số dải tần (Bands) & Bảng toàn bộ Preset cài sẵn

#### A. Dải tần số (trích xuất từ `p244kf/C9110a.m15658d`)
- **Chế độ 10-Band (mặc định trên Android ≥ 9):**
  `31.25 Hz`, `62.5 Hz`, `125 Hz` *(cutoff DynamicsProcessing = 145 Hz)*, `250 Hz`, `500 Hz`, `1 kHz`, `2 kHz`, `4 kHz`, `8 kHz`, `16 kHz`
  *(Nhãn hiển thị trên UI: `31`, `62`, `125`, `250`, `500`, `1k`, `2k`, `4k`, `8k`, `16k`; phạm vi gain: **-15.0 dB đến +15.0 dB**).*
- **Chế độ 5-Band (tùy chọn / Legacy mode):**
  `60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, `14 kHz`
  *(Nhãn hiển thị: `60Hz`, `230Hz`, `910Hz`, `3kHz`, `14kHz`; có sẵn hàm chuyển đổi nội suy 5↔10 band tại `C9110a.m15656b` và `m15663i`).*

#### B. 19 Bộ Preset EQ (18 Preset có sẵn + Custom — đơn vị: dB)

**Bảng 10-Band (`31`, `62`, `125`, `250`, `500`, `1k`, `2k`, `4k`, `8k`, `16k`):**

| # | Tên Preset | 31 Hz | 62 Hz | 125 Hz | 250 Hz | 500 Hz | 1 kHz | 2 kHz | 4 kHz | 8 kHz | 16 kHz |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | **Normal** | +3.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | +3.0 |
| 2 | **Classical** | +5.0 | +4.0 | +3.0 | +1.0 | -2.0 | +1.0 | +3.0 | +4.0 | +4.0 | +5.0 |
| 3 | **Dance** | +6.0 | +5.0 | +3.0 | +1.0 | 0.0 | +2.0 | +3.0 | +4.0 | +2.0 | +1.0 |
| 4 | **Flat** | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| 5 | **Folk** | +3.0 | +2.0 | +1.0 | +0.5 | 0.0 | 0.0 | +2.0 | +2.0 | 0.0 | -1.0 |
| 6 | **Heavy Metal** | +4.0 | +3.0 | +2.0 | +1.0 | +5.0 | +9.0 | +8.0 | +5.0 | +3.0 | 0.0 |
| 7 | **Hip Hop** | +5.0 | +4.0 | +3.6 | +3.2 | +3.0 | 0.0 | +0.5 | +1.0 | +2.0 | +3.0 |
| 8 | **Jazz** | +4.0 | +3.0 | +2.0 | +1.0 | 0.0 | -2.0 | 0.0 | +2.0 | +4.0 | +5.0 |
| 9 | **Pop** | -1.0 | 0.0 | +2.0 | +3.0 | +4.0 | +5.0 | +3.0 | +1.0 | 0.0 | -2.0 |
| 10 | **Rock** | +5.0 | +4.5 | +4.0 | +3.0 | +1.0 | -1.0 | +1.0 | +3.0 | +4.0 | +5.0 |
| 11 | **Acoustic** | +7.0 | +6.0 | +5.0 | +3.0 | +1.0 | 0.0 | +2.0 | +4.0 | +4.0 | +4.0 |
| 12 | **Vocal Boost** | -3.0 | -2.0 | -1.5 | -1.0 | +1.0 | +4.0 | +3.5 | +3.0 | +2.5 | +2.0 |
| 13 | **Bass Boost** | +10.0 | +7.0 | +4.0 | +3.0 | +2.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| 14 | **Treble Boost** | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | +1.0 | +2.0 | +3.0 | +5.0 | +6.0 |
| 15 | **Deep House** | +6.0 | +6.0 | +5.0 | +4.0 | 0.0 | -1.0 | +1.0 | +4.0 | +2.0 | -1.0 |
| 16 | **EDM** | +6.0 | +4.0 | +2.0 | 0.0 | +1.0 | +3.0 | +1.0 | 0.0 | -0.5 | -1.0 |
| 17 | **R&B** | +4.0 | +3.0 | +2.0 | +1.0 | +1.0 | +1.0 | +3.0 | +5.0 | +5.0 | +5.0 |
| 18 | **Dream** | +8.0 | +7.0 | +6.0 | +1.0 | 0.0 | -4.0 | -4.5 | -5.0 | -5.5 | -6.0 |
| 19 | **Custom** | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |

**Bảng 5-Band (`60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, `14 kHz`):**

| # | Tên Preset | 60 Hz | 230 Hz | 910 Hz | 3.6 kHz | 14 kHz |
|---:|---|---:|---:|---:|---:|---:|
| 1 | **Normal** | +3.0 | 0.0 | 0.0 | 0.0 | +3.0 |
| 2 | **Classical** | +5.0 | +3.0 | -2.0 | +4.0 | +4.0 |
| 3 | **Dance** | +6.0 | 0.0 | +2.0 | +4.0 | +1.0 |
| 4 | **Flat** | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| 5 | **Folk** | +3.0 | 0.0 | 0.0 | +2.0 | -1.0 |
| 6 | **Heavy Metal** | +4.0 | +1.0 | +9.0 | +3.0 | 0.0 |
| 7 | **Hip Hop** | +5.0 | +3.0 | 0.0 | +1.0 | +3.0 |
| 8 | **Jazz** | +4.0 | +2.0 | -2.0 | +2.0 | +5.0 |
| 9 | **Pop** | -1.0 | +2.0 | +5.0 | +1.0 | -2.0 |
| 10 | **Rock** | +5.0 | +3.0 | -1.0 | +3.0 | +5.0 |
| 11 | **Acoustic** | +7.0 | +3.0 | 0.0 | +4.0 | +4.0 |
| 12 | **Vocal Boost** | -3.0 | -1.0 | +4.0 | +3.0 | +2.0 |
| 13 | **Bass Boost** | +10.0 | +3.0 | 0.0 | 0.0 | 0.0 |
| 14 | **Treble Boost** | 0.0 | 0.0 | +1.0 | +3.0 | +6.0 |
| 15 | **Deep House** | +6.0 | +6.0 | -1.0 | +4.0 | -1.0 |
| 16 | **EDM** | +6.0 | 0.0 | +3.0 | 0.0 | -1.0 |
| 17 | **R&B** | +4.0 | +1.0 | +1.0 | +5.0 | +5.0 |
| 18 | **Dream** | +8.0 | +6.0 | -4.0 | -5.0 | -6.0 |
| 19 | **Custom** | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |

#### C. 6 Preset Reverb (`PresetReverb`)
`0: None`, `1: Small room`, `2: Medium room`, `3: Large room`, `4: Medium hall`, `5: Large hall`.

---

### 4.3. Danh sách Tính năng & Cấu trúc Màn hình chính

#### A. Cấu trúc màn hình chính (`res/layout/activity_main.xml`)
Bố cục dọc dạng thẻ (`NestedScrollView` chứa các `MaterialCardView`):
1. **Top Toolbar (`MaterialToolbar`):** Tên app + menu 3 chấm (`Load Profile`, `Save as Profile`, `Attach to Global Mix`, `Settings`, `About`; bản gốc có thêm `Remove Ads`).
2. **Banner cảnh báo lỗi (`errorLayout`):** Hiện khi không bind được service hoặc xung đột EQ khác.
3. **Thẻ Equalizer (`cv_eq`):**
   - Header: tiêu đề `"Equalizer"` + công tắc `JSwitch` (`sw_eq`).
   - Vùng đồ thị: Custom view `Curve` (vẽ đường cong Bezier + gradient nền phía sau các thanh trượt) chồng với `LinearLayout` chứa 5 hoặc 10 thanh trượt dọc (`SeekBar` 0..3000 tương ứng -15..+15 dB). Chạm vào giá trị cho phép mở `bottom_sheet_set_value` để nhập số chính xác.
   - Footer: nhãn `"Presets"` + `AppCompatSpinner` chọn 1 trong 19 preset.
4. **Thẻ Reverb (`cv_reverb`, ẩn mặc định — bật trong Settings):** Tiêu đề + `JSwitch` + thanh trượt rời rạc 6 mức (`0..5`) + tên phòng Reverb.
5. **Hàng 3 thẻ núm xoay vòng cung (3 cột ngang bằng nhau, dùng custom view `ArcSeekBar`):**
   - **Bass Boost (`cv_bass_boost`):** `ArcSeekBar` (0–100%), nhãn `%`, `JSwitch`.
   - **Loudness (`cv_loudness`):** `ArcSeekBar` (0–100%), nhãn `%`, `JSwitch`.
   - **Virtualizer (`cv_vir`):** `ArcSeekBar` (0–100%), nhãn `%`, `JSwitch`.
6. **Thẻ Channel Balance (`cv_channel_balance`, ẩn mặc định — bật trong Settings):** Tiêu đề + `JSwitch` + `MidSeekBar` (thanh trượt có tâm 0 ở giữa, L/R hiển thị `%`) + nút `RESET`.
7. **Thẻ Volume (`cv_volume`, bật/tắt trong Settings):** Thanh trượt điều chỉnh trực tiếp `AudioManager.STREAM_MUSIC`.
8. **Thanh trạng thái dưới cùng (`ll_info`):**
   - Chip `tv_attach_info`: hiển thị app nhạc đang gắn (hoặc `"Global Mix"`).
   - Chip `tv_profile_name`: hiển thị tên Custom Profile đang áp dụng (chạm để mở Bottom Sheet chọn/quản lý profile).

#### B. Các màn hình phụ & CSDL nội bộ (`AppDatabase` — Room SQLite v6)
- **Quản lý Profile tùy chỉnh (Custom Profiles):** Lưu toàn bộ trạng thái EQ (mảng gain các band), BassBoost, Loudness, Virtualizer, Reverb, Channel Balance cùng công tắc bật/tắt tương ứng trong bảng `custom_preset`.
- **Thiết bị đã kết nối (`ConnectedDeviceActivity`):** Bảng `audio_devices` (mặc định có `Speaker`, `Headphones`, tự động thêm các thiết bị `Bluetooth` khi kết nối) ánh xạ với bảng `auto_apply_config` để tự động nạp Profile theo thiết bị.
- **Sao lưu & Khôi phục (`BackupRestoreActivity`):** Xuất/nhập danh sách Profile tùy chỉnh.
- **Giao diện (`ThemeChooserActivity`):** Chọn theme Sáng/Tối/AMOLED và màu nhấn (Accent Color).
- **Cài đặt (`AppSettingsActivity` / `res/xml/pref.xml`):** Chuyển 10-Band/5-Band, Legacy Mode, Bass Boost Frequency (10–150 Hz), Bass Boost Max Gain (5–30 dB), Loudness Max Gain (5–30 dB), Frame Duration (ms), Always Global Mix, Only Music Players, Fallback Sticky Service, Ngôn ngữ (19 ngôn ngữ, có Tiếng Việt).

---

## 5. Gợi ý Kiến trúc Thiết kế lại 2 Bản Sạch (Android + Windows PC)

Để xây dựng bộ ứng dụng **MPSound** hoàn toàn sạch, mã nguồn mở/tự chủ, không quảng cáo, không tracking và đồng bộ preset giữa Android và Windows PC:

### 5.1. Định dạng Profile JSON dùng chung (Cross-platform Schema)
Thiết kế một JSON schema duy nhất cho cả Android và Windows (hỗ trợ Export/Import trực tiếp giữa 2 máy):
```json
{
  "schemaVersion": 1,
  "name": "My Headphone Profile",
  "bandCount": 10,
  "bandsHz": [31.25, 62.5, 125, 250, 500, 1000, 2000, 4000, 8000, 16000],
  "eqEnabled": true,
  "eqGainsDb": [3.0, 2.0, 0.5, 0.0, 0.0, 1.0, 2.0, 3.0, 2.5, 1.5],
  "bassBoost": { "enabled": true, "freqHz": 80, "gainDb": 6.0, "maxGainDb": 15.0 },
  "loudness": { "enabled": false, "gainDb": 0.0, "maxGainDb": 20.0 },
  "channelBalance": { "enabled": false, "pan": 0.0 },
  "spatializer": { "enabled": false, "strength": 0.0 },
  "reverb": { "enabled": false, "preset": "none" },
  "limiter": { "enabled": true, "thresholdDb": -0.5, "releaseMs": 50 }
}
```

### 5.2. Bản sạch Android (Kotlin + Jetpack Compose / Material 3)
- **Quyền tối giản tuyệt đối (Offline 100%):**
  - Chỉ giữ: `MODIFY_AUDIO_SETTINGS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` (API 33+), và tùy chọn `RECEIVE_BOOT_COMPLETED` / `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
  - **Loại bỏ hoàn toàn:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID`, `ACCESS_ADSERVICES_*`, `READ/WRITE_EXTERNAL_STORAGE` (dùng Storage Access Framework `ACTION_CREATE_DOCUMENT`/`ACTION_OPEN_DOCUMENT` cho Backup/Restore).
- **Audio Engine:**
  - Chọn `minSdk = 28` (Android 9+) để dùng **duy nhất `DynamicsProcessing`** (gọn, ổn định, hỗ trợ 10-band, Pre-EQ Bass Boost, Limiter + Channel Balance, tránh nợ kỹ thuật của Legacy `Equalizer`/`BassBoost`).
  - Giữ cơ chế Hybrid Session (`OPEN_AUDIO_EFFECT_CONTROL_SESSION` + fallback `sessionId = 0` Global Mix + nút chuyển nhanh chế độ).
  - Dùng `AudioManager.registerAudioDeviceCallback()` (API 23+, hiện đại và chính xác hơn `MediaRouter` cũ) để tự động nhận diện Speaker / Wired / USB-DAC / từng thiết bị Bluetooth và tự áp Profile.

### 5.3. Bản sạch Windows PC (C++ DSP Engine + Giao diện Desktop)
Khác với Android (hệ điều hành cấp sẵn `DynamicsProcessing`), trên Windows để áp Equalizer **toàn hệ thống (system-wide, tương đương Global Mix)** cho mọi ứng dụng (Spotify, Chrome, Game, trình phát nhạc):
- **Kiến trúc Audio Hook (chọn 1 trong 2 hướng):**
  1. **Hướng chuẩn tối ưu nhất — Windows Audio Processing Object (APO — SFX/MFX/EFX):** Viết COM DLL đăng ký gắn vào WASAPI Audio Endpoint (cách hoạt động của *Equalizer APO* / *FxSound* / *Dolby Access*). Độ trễ cực thấp, không cần cài virtual soundcard, áp dụng trực tiếp từng thiết bị đầu ra (Loa, Tai nghe USB, Bluetooth) và tự động đổi Profile khi người dùng đổi Default Playback Device qua `IMMNotificationClient`.
  2. **Hướng thay thế dễ triển khai UI trước — Virtual Audio Device + WASAPI Loopback/Render Bridge:** Tạo thiết bị phát ảo (VD: driver ảo), bắt luồng PCM float32 qua WASAPI, xử lý DSP trong tiến trình user-space rồi đẩy ra thiết bị thật. (Độ trễ nhỉnh hơn APO một chút nhưng dễ debug).
- **Lõi DSP C++ (Biquad IIR + Limiter — ánh xạ 1-1 với Android `DynamicsProcessing`):**
  - **Pre-EQ (Bass Boost):** 1 bộ lọc **Low-Shelf Biquad** (RBJ Audio EQ Cookbook) với `fc = bassBoost.freqHz` (mặc định 80 Hz), `Q = 0.707`, `gain = bassBoost.gainDb`.
  - **Post-EQ (10-Band Graphic EQ):** Chuỗi nối tiếp **10 bộ lọc Peaking EQ Biquad** (Direct Form II Transposed, tính toán `double` nội bộ tránh nhiễu lượng tử ở tần số thấp 31–62 Hz) tại 10 tần số ISO chuẩn (`31.25 Hz .. 16 kHz`, `Q ≈ 1.414` cho độ rộng 1 quãng tám).
  - **Channel Balance:** Nhân hệ số tuyến tính theo kênh `gainL = 10^(-20 * max(0, pan) / 20)`, `gainR = 10^(20 * min(0, pan) / 20)` (khớp 100% công thức với bản Android).
  - **Loudness + Anti-Clipping Limiter:** Make-up gain + **Lookahead Soft/Hard Limiter** (threshold `-0.5 dBFS`, attack `1–2 ms`, release `50–100 ms`) để tăng âm lượng an toàn mà không bị vỡ tiếng.
  - **Spatializer / Virtualizer (tùy chọn):** Bộ xử lý **Mid-Side (M/S) Stereo Widener** hoặc Crossfeed cho tai nghe.
- **Tầng giao diện Desktop:** Tauri / WinUI 3 / Qt / Flutter Desktop giao tiếp với APO/DSP service qua Shared Memory hoặc Named Pipe (cập nhật hệ số Biquad không gây tiếng "bụp"/zipper noise bằng cách nội suy mượt tham số — parameter smoothing).
