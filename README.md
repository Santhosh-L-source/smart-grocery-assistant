# Smart Store Management System

An AI-powered, bilingual (English & Tamil) grocery store management platform built with Spring Boot (Java 21) and React (Vite + Tailwind CSS).

---

## 👥 Fixed Store Users & Roles

The system uses fixed ID-based employee logins with role-based access control. Public registration and open account creation are permanently disabled. Four fixed user accounts are seeded on first startup:

| Employee / Admin ID | Name | Role | Responsibilities & Access Permissions |
|---|---|---|---|
| **1509** | **Selvi** | `STAFF` | Billing POS, Scanner (camera scan & product price lookup), read-only Products |
| **5780** | **Santhosh** | `STAFF` | Billing POS, Scanner (camera scan & product price lookup), read-only Products |
| **7372** | **Loganathan** | `STAFF` | Billing POS, Scanner (camera scan & product price lookup), read-only Products |
| **Admin@5780** | **Admin** | `ADMIN` | Full Admin Panel, Product Management (Add/Edit products: Name, Price, Unit), Price Updates, Total Products Sold & Revenue Dashboard, Sales Audit History |

---

## 🔐 Authentication & Access Control

- **ID-Only Login**: Direct login using Employee ID (`1509`, `5780`, `7372`) or Admin ID (`Admin@5780`). No password entry is required.
- **Admin Exclusive Operations**:
  - Adding products and updating prices (`POST/PUT/DELETE /api/products/**`, `/price-update`).
  - Total products sold, sales revenue metrics, and full sales history (`/api/dashboard/**`, `/api/sales`).
  - Access restricted via Spring Security (`hasRole('ADMIN')`); staff calls return `HTTP 403 Forbidden`.
- **Staff Operations**:
  - POS Billing (`/billing`).
  - Camera Barcode/QR Scanner & Name Lookup (`/scanner`): Staff can scan an item or search by name to view the current price set by Admin, with one-click "Add to Bill".
  - Products catalog in read-only mode (`/products`).
- **Simplified Product Schema**:
  - Products only require: **Product Name**, **Selling Price (₹)**, and **Unit** (Brand, Category, Description, Stock, Barcode, and QR are omitted).
- **Audit Traceability**:
  - `created_by` on sales, price changes, and inventory actions records the employee name (`Selvi`, `Santhosh`, `Loganathan`, `Admin`).

---

## ⚙️ Environment Configuration

Set these variables in the root `.env` file (loaded automatically by `mvnw.ps1` and the application):

```properties
# Database Configuration (PostgreSQL)
DB_HOST=localhost
DB_PORT=5432
DB_NAME=grocery_store
DB_USERNAME=postgres
DB_PASSWORD=5780

# Backend Server Configuration
SERVER_PORT=8080

# JWT Authentication Secret (HMAC-SHA256 256-bit key)
JWT_SECRET=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970
JWT_EXPIRATION_MS=86400000

# Groq AI Voice Assistant Configuration
GROQ_API_KEY=your_groq_api_key_here
GROQ_MODEL=openai/gpt-oss-20b

# Frontend Vite Configuration
VITE_API_BASE_URL=/api
PORT=5173

# Initial User Passwords (Seeded on first startup - BCrypt hashed)
SEED_PASSWORD_1509=Selvi@1509
SEED_PASSWORD_5780=Santhosh@5780
SEED_PASSWORD_7372=Loganathan@7372
SEED_PASSWORD_ADMIN_5780=Admin@5780
```

---

## 🚀 Running the Application

### 1. Backend (Spring Boot)
```powershell
cd backend
.\mvnw clean install
.\mvnw spring-boot:run
```

### 2. Frontend (React + Vite)
```powershell
cd frontend
npm install
npm run dev
```
Open [http://localhost:5173](http://localhost:5173) in your browser.

---

## 📷 AI Product Image Recognition (CLIP + pgvector + OCR)

- **pgvector Installation (Ubuntu / Debian)**:
  ```bash
  sudo apt install postgresql-16-pgvector
  ```
  Then run [`db/setup.sql`](./db/setup.sql) (`CREATE EXTENSION IF NOT EXISTS vector;`).
- **Visual Product Registration**: Admin uploads/captures up to 10 photos per product (JPEG/PNG/WebP, max 2 MB). Browser computes 512-dim `Xenova/clip-vit-base-patch32` embeddings across 5 variants (`original`, `dark`, `blur`, `rotate`, `zoom`).
- **Persistent Storage**: Reference images & 256px thumbnails are stored in PostgreSQL `product_images` (`BYTEA`), and 512-dim vectors are indexed in `product_image_embeddings` (`vector(512)` with HNSW cosine index `<=>`).
- **Confidence Tiers & Calibration** (*Calibrate with your own products.*):
  - `STORE_RECOGNITION_HIGH=0.85`: High-confidence match displayed with PostgreSQL-verified price & stock.
  - `STORE_RECOGNITION_LOW=0.65`: Moderate confidence — top 3 candidates presented for staff selection.
  - Below `0.65`: `NONE` — staff guided to retake or search by name/voice.
  - `STORE_RECOGNITION_OCR_BOOST=0.05`: Optional Tesseract.js OCR boost when product name/brand appears on packaging.
- **Redis Caching**:
  - Supports `REDIS_ENABLED`, `REDIS_URL` (TLS/Upstash), or `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` / `REDIS_SSL`.
  - Caches catalog details, normalized searches, categories, and dashboard summaries. PostgreSQL remains the permanent source of truth for all prices, stock, and billing.
- **Safety & Billing Integrity**: Product selling prices and stock are strictly retrieved from PostgreSQL and cannot be altered by AI models or stale Redis cache. Staff must explicitly confirm before adding an item to a bill.

