# EcoNova GreenLens (Monorepo)

**"Scan Smarter. Choose Greener."**

EcoNova GreenLens is an AI-powered sustainability scanner and eco-friendly recommendation ecosystem. This repository contains the complete codebase for the EcoNova GreenLens platform, including a Web Frontend, an AI Integration Backend, and a Native Android Mobile App.

---

## Repository Structure

The project is organized as a monorepo with three primary components:

```text
econova-greenlens/
├── frontend/        # Next.js 15 Web Application & User Dashboard
├── backend/         # FastAPI AI Processing & Caching Service (Python)
└── android-app/     # Native Android Client (Kotlin / Jetpack Compose)
```

---

## Components Overview

### 1. Web Frontend (`/frontend`)
The web client provides the primary user dashboard, analytics, and scan interface.
* **Tech Stack:** Next.js 15 (App Router), React 19, TypeScript, Tailwind CSS, ShadCN UI, Framer Motion.
* **Database:** Prisma ORM with PostgreSQL.
* **Authentication:** NextAuth.js (v5) with secure JWT tokens.
* **Key Features:** User scan history dashboard, interactive alternative recommendations, responsive image capture.

### 2. AI Backend (`/backend`)
The backend service processes product details and image scans using state-of-the-art vision models.
* **Tech Stack:** FastAPI, Python, Google GenAI SDK, Pydantic, Uvicorn.
* **AI Orchestration:** Sequences requests starting with Google Gemini (`gemini-3.5-flash`, etc.) and falls back to Groq/Grok if rate limits or errors occur.
* **Performance:** Implements local request caching (`backend_cache.json`) to minimize redundant API calls and lower costs.

### 3. Android Mobile App (`/android-app`)
A native Android app that allows users to scan products directly from their mobile camera on the go.
* **Tech Stack:** Kotlin, Gradle Kotlin DSL, Jetpack Compose.
* **Integrations:** Connects directly to the backend API for real-time sustainability evaluations.

---

## Getting Started

Refer to the individual README files in each sub-directory for detailed configuration and deployment guides:

* [Frontend Setup Guide](frontend/README.md)
* **Backend Setup:** Install Python requirements from `requirements.txt` and launch `main.py` via Uvicorn.
* **Android App Setup:** Open the `android-app/` folder in Android Studio and build/run on an emulator or device.

---

## License

This project is licensed under the MIT License.
