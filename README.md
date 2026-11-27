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

## 📷 AI Product Image Recognition

- **Visual Product Registration**: During product creation, Admin can capture reference photos with a camera or upload image files.
- **Persistent Storage**: Reference images are stored in `backend/uploads/products/` and metadata stored in PostgreSQL `product_images`.
- **Vector Embeddings**: 512-dimensional L2-normalized image embeddings are generated and stored during registration.
- **pgvector Evaluation**: Evaluated native `pgvector` vs serialized text vector representation. The portable serialized architecture enables cross-platform zero-dependency vector dot-product cosine similarity calculation in PostgreSQL and in-memory cache.
- **Confidence Tiers**:
  - **HIGH (>= 82%)**: Automatic high-confidence match displayed immediately with PostgreSQL-verified price.
  - **MEDIUM (60% - 82%)**: Top 3 matching product choices presented for cashier confirmation.
  - **LOW (< 60%)**: Staff guided to manual search or rescanning.
- **Safety & Billing Integrity**: Product selling prices are strictly retrieved from PostgreSQL and cannot be altered by AI models. Staff can adjust item quantities (`-`, `+`, quick chips `+2`, `+5`, `+10`) and add directly to bill.

