# Smart Store - Production Deployment Guide (Render & Docker)

This guide provides step-by-step instructions for deploying the **AI-Powered Smart Store Application** using **Docker** and **Render Cloud Platform**.

---

## 1. Architecture Overview

* **Database**: Neon Serverless PostgreSQL (`ep-proud-king-befp6yaa-pooler.c-9.us-east-2.aws.neon.tech:5432/neondb`) — Cloud hosted, persistent, SSL-encrypted.
* **Backend**: Spring Boot 3.3.5 (Java 21) REST API with pure Java rotation-invariant HSV vision recognition engine & JWT security.
* **Frontend**: React 19 + Vite + Tailwind CSS SPA, embedded directly into Spring Boot static resources.
* **Single-Container Fullstack**: A single Docker container serves both the web frontend (`/`) and all REST API endpoints (`/api/*`), completely eliminating CORS issues.
* **Mobile App (Android APK)**: Connects to the public HTTPS URL from anywhere (5G/4G cellular data or Wi-Fi).

---

## 2. Option A: Deploy to Render Cloud (Recommended)

Render gives you a free, public HTTPS URL (`https://smart-store-app.onrender.com`).

### Step 1: Push Project to GitHub
1. Create a new repository on [GitHub](https://github.com/new) (e.g. `smart-store`).
2. Push your project code:
   ```bash
   git init
   git add .
   git commit -m "feat: complete Smart Store with Docker & Render setup"
   git branch -M main
   git remote add origin https://github.com/<your-username>/smart-store.git
   git push -u origin main
   ```

### Step 2: Deploy on Render
1. Go to your [Render Dashboard](https://dashboard.render.com/).
2. Click **New +** -> **Blueprints**.
3. Connect your GitHub repository (`smart-store`).
4. Render detects [`render.yaml`](./render.yaml) automatically:
   * **Service Name**: `smart-store-app`
   * **Runtime**: Docker (using multi-stage [`Dockerfile`](./Dockerfile))
   * **Environment Variables**: Automatically pre-configured for Neon PostgreSQL, JWT, and Groq AI.
5. Click **Apply**.
6. Render builds the React frontend, builds the Spring Boot JAR, and spins up the live container in ~3-4 minutes.

### Step 3: Access Your Live Application
* **Web Portal (Admin & Billing)**: `https://<your-render-subdomain>.onrender.com`
* **Health Check & API**: `https://<your-render-subdomain>.onrender.com/api/products`

---

## 3. Option B: Run Locally with Docker Desktop

If you want to run the containerized application on your local machine:

### Step 1: Start Docker Desktop
Ensure Docker Desktop is running on Windows.

### Step 2: Build and Run
From the project root folder:
```powershell
docker compose up --build -d
```

### Step 3: Verify Running Container
```powershell
docker ps
```
Access the application at `http://localhost:8080`.

To stop the container:
```powershell
docker compose down
```

---

## 4. Connecting the Android Mobile App to Deployed Cloud URL

Once deployed to Render (e.g., `https://smart-store-app.onrender.com`):

1. Open the **Smart Store** app on your phone.
2. Under the login box, tap **"Server Settings"**.
3. Enter your live Render URL:
   ```
   https://<your-render-subdomain>.onrender.com
   ```
4. Tap **"Save Server"**.
5. You can now log in and scan products from anywhere in the world on mobile data (5G/4G) without needing USB cables or local Wi-Fi!

---

## 5. Environment Variables Reference

| Variable | Description | Value |
|---|---|---|
| `PORT` | Container listen port | `8080` |
| `SPRING_DATASOURCE_URL` | Neon PostgreSQL JDBC connection string | `jdbc:postgresql://ep-proud-king-befp6yaa-pooler.c-9.us-east-2.aws.neon.tech:5432/neondb?sslmode=require` |
| `DB_USERNAME` | Database username | `neondb_owner` |
| `DB_PASSWORD` | Database password | `npg_r5sYCHmSGOn1` |
| `JWT_SECRET` | HMAC-SHA256 signature secret | `404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970` |
| `JWT_EXPIRATION_MS` | Session expiration in ms | `86400000` (24 Hours) |
| `GROQ_API_KEY` | Groq AI API key for voice assistant | `your_groq_api_key_here` |
| `GROQ_MODEL` | AI Model | `openai/gpt-oss-20b` |
