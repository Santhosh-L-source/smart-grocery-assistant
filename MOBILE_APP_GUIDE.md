# Smart Store Mobile Application Guide

## 📱 Mobile Application Overview
The Smart Store Management System has been packaged into a native Android application (`com.smartstore.app`) and progressive mobile web app.

### 📦 Installable APK Location
The compiled and signed debug APK is ready for immediate installation:
- **Direct APK**: [SmartStore.apk](file:///c:/Users/victus/Downloads/Grocery_application/SmartStore.apk) (Size: ~4.96 MB)
- **Backup Directory**: [mobile-app/SmartStore.apk](file:///c:/Users/victus/Downloads/Grocery_application/mobile-app/SmartStore.apk)

---

## 🚀 How to Install on Android Phone

### Option A: Direct Transfer & Install (Easiest)
1. Copy [SmartStore.apk](file:///c:/Users/victus/Downloads/Grocery_application/SmartStore.apk) to your phone (via USB cable, Google Drive, WhatsApp, or local file sharing).
2. On your phone, tap on `SmartStore.apk` to open it.
3. If prompted with *"Install from Unknown Sources"*, tap **Allow / Settings** and grant permission for your file manager or browser.
4. Tap **Install** and open **Smart Store**.

### Option B: ADB USB Install (For Developers)
If your phone is connected to your PC with USB debugging enabled:
```bash
adb install -r SmartStore.apk
```

### Option C: Instant Mobile Browser / PWA (Zero Install)
You can also open the application directly on your phone's browser (Chrome):
- **URL**: `http://10.13.29.221:5173`
- Tap Chrome menu (**⋮**) -> **Add to Home screen** / **Install App**.

---

## ⚙️ Connecting Phone to Local Backend
1. Ensure your phone is connected to the **same Wi-Fi network** as your computer.
2. The app is preconfigured to talk to the backend at:
   ```
   http://10.13.29.221:8080/api
   ```
3. If your computer's IP address changes, you can adjust it directly inside the app:
   - On the **Login screen**, tap **"⚙️ Server Settings"** at the bottom.
   - Enter your computer's current IP address (e.g. `http://<YOUR_PC_IP>:8080`).
   - Tap **Save & Apply**.

---

## 🔑 Login Credentials (ID Only)

| Role | Login ID | Default Landing Page | Permissions |
|---|---|---|---|
| **Admin** | `Admin@5780` | `/admin` | Manage products, update prices, upload product reference images, view sales reports & analytics |
| **Staff 1** | `1509` | `/billing` | Camera product image scanner, product price check, billing & checkout |
| **Staff 2** | `5780` | `/billing` | Camera product image scanner, product price check, billing & checkout |
| **Staff 3** | `7372` | `/billing` | Camera product image scanner, product price check, billing & checkout |

---

## 📷 Mobile Hardware Features
- **Camera Permissions**: Native permissions granted for real-time camera scanning of products.
- **Audio / Mic Permissions**: Voice search / commands supported in mobile WebView.
- **Bottom Navigation**: Fast access to Billing, AI Scanner, and Products directly with one thumb.
- **Native Touch Responsive Layout**: Full mobile drawer menu, sticky action buttons, and touch-optimized quantity counters.
