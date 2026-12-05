# MakeMyTrip / MakeMyTour — Full-Stack Travel Booking Platform

A full-stack travel booking and management platform inspired by MakeMyTrip, built with **Spring Boot 3.4 (Java 17)**, **MongoDB**, and **Next.js 15 (React 19 + TypeScript)**.

It goes beyond basic flight and hotel search by including real-time **Server-Sent Events (SSE)** updates, a **Live Flight Status Radar**, a **Dynamic Pricing & Price Freeze Engine**, **3D Room & Interactive Seat Selection**, **Personalized Recommendations**, **Sentiment-Analyzed Reviews with Moderation**, **Automated Refund Workflows**, and **VAPID Web Push Notifications**.

---

## Table of Contents

- [Key Features](#key-features)
- [Architecture](#architecture)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Prerequisites](#prerequisites)
- [Getting Started](#getting-started)
  - [1. Backend Configuration & Startup (Spring Boot)](#1-backend-configuration--startup-spring-boot)
  - [2. Frontend Configuration & Startup (Next.js)](#2-frontend-configuration--startup-nextjs)
- [Docker Support](#docker-support)
- [API Overview](#api-overview)
- [Testing](#testing)
- [Additional Documentation](#additional-documentation)

---

## Key Features

- **User Accounts & Admin Portal**: Registration, login, profile management (`/profile`), and an admin dashboard (`/admin`) to manage users, flights, hotels, and moderation queues.
- **Flight & Hotel Booking**: Search and filter flights and hotels, book trips (`/book-flight/[id]`, `/book-hotel/[id]`), and view booking history.
- **Live Flight Status & Radar (`/flight-status`)**:
  - Real-time status streaming via SSE (`/api/flight-status/stream`).
  - Multi-flight watchlist tracking, delay reasons, revised ETAs, and flight simulation endpoints (`/simulate`, `/simulate-random`, `/simulate-all`).
- **Dynamic Pricing & Price Freeze (`/dynamic-pricing`)**:
  - Live fare calculation, competitor price comparison, and historical price charts.
  - Lock/freeze fares temporarily with expiration tracking, apply promotional coupons, and receive real-time price updates via SSE.
- **Interactive Seat, Room & 3D Showcase**:
  - Visual `FlightSeatPicker` and `HotelRoomPicker` with seat/room reservation & release endpoints.
  - 3D room showcase (`Home3DRoomShowcase` / `Room3DViewer`) and saved user travel preferences.
- **Personalized Recommendations**:
  - Tailored travel suggestions with user feedback loops and live SSE updates.
- **Reviews, Sentiment Analysis & Moderation**:
  - Ratings, replies, helpful votes, and photo uploads (`/api/reviews/upload`).
  - Automated review sentiment analysis (`ReviewSentimentAnalyzer`) and flagged-review moderation panel with live SSE streams.
- **Cancellations & Refund Tracking**:
  - Refund amount calculation, cancellation requests, scheduled background refund status progression (`RefundStatusScheduler`), and admin status updates.
- **Notifications & Web Push**:
  - Real-time in-app notification stream via SSE and browser Web Push notifications using VAPID keys.

---

## Architecture

```mermaid
flowchart LR
    Client["Next.js 15 Frontend<br/>(React 19, Redux Toolkit, Tailwind)"]
    API["Spring Boot 3.4 Backend<br/>(REST Controllers + SSE Streams)"]
    DB[("MongoDB<br/>(InternshipMakemytrip)")]
    Push["Web Push<br/>(VAPID / BouncyCastle)"]

    Client -- "REST (Axios) & SSE" --> API
    API -- "Spring Data MongoDB" --> DB
    API -- "Push Notifications" --> Push
    Push -. "Service Worker" .-> Client
```

---

## Tech Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 17, Spring Boot 3.4.1, Spring Web, Spring Data MongoDB, Spring Security, Spring Validation, Lombok |
| **Frontend** | Next.js 15.1.4, React 19, TypeScript 5, Tailwind CSS 3.4, Radix UI, Redux Toolkit, Axios, Lucide Icons |
| **Database** | MongoDB |
| **Real-Time & Push** | Server-Sent Events (SSE), `nl.martijndwars:web-push` (5.1.1), BouncyCastle (`bcprov-jdk18on`) |
| **Testing** | JUnit 5, Spring Boot Test, Mockito, Playwright, Node.js API & Load test runners |
| **Containerization** | Docker (Multi-stage Maven 3.9.5 + Eclipse Temurin 17 JRE) |

---

## Project Structure

```text
make-my-trip-clone-springboot/
├── src/
│   ├── main/java/com/makemytrip/makemytrip/
│   │   ├── config/          # Security & Scheduling configuration
│   │   ├── controllers/     # REST & SSE controllers (13 controllers)
│   │   ├── exceptions/      # Domain exceptions & global handlers
│   │   ├── models/          # MongoDB documents & DTOs
│   │   ├── repositories/    # Spring Data MongoDB repositories
│   │   └── services/        # Business logic, schedulers & sentiment analysis
│   ├── main/resources/      # application.properties
│   └── test/                # Unit & integration tests + application-test.properties
├── makemytour/              # Next.js 15 frontend application
│   ├── src/
│   │   ├── api/             # Axios API client & endpoint wrappers
│   │   ├── components/      # UI components (Flights, Hotel, Pricing, Rooms, Reviews)
│   │   ├── pages/           # Next.js Pages Router routes
│   │   ├── store/           # Redux Toolkit store
│   │   └── styles/          # Global Tailwind styles
│   ├── .env.example         # Frontend environment template
│   └── package.json         # Frontend dependencies & test scripts
├── testing/                 # End-to-end, API, browser, and load tests
│   ├── helpers/
│   ├── load/
│   ├── specs/
│   └── run_all_tests.js
├── uploads/                 # Uploaded review photos
├── CONFIGURATION_GUIDE.md   # Detailed setup & Live Flight Status API guide
├── Dockerfile               # Backend container build
└── pom.xml                  # Maven build & dependencies
```

---

## Prerequisites

Ensure the following are installed on your machine:

- **Java Development Kit (JDK) 17** or higher
- **Maven** (or use the included `./mvnw` / `mvnw.cmd` wrapper)
- **Node.js 20+** and **npm**
- **MongoDB** (local instance on `localhost:27017` or a MongoDB Atlas connection string)

---

## Getting Started

### 1. Backend Configuration & Startup (Spring Boot)

The backend runs on port **`8081`** by default (`src/main/resources/application.properties`) and reads its database and Web Push settings from environment variables:

| Variable | Description | Example |
|---|---|---|
| `MongoDB_URL` | MongoDB connection URI | `mongodb://localhost:27017/InternshipMakemytrip` |
| `WEB_VAPID_PUBLIC_KEY` | VAPID public key for Web Push | *(your generated VAPID public key)* |
| `WEB_VAPID_PRIVATE_KEY` | VAPID private key for Web Push | *(your generated VAPID private key)* |
| `WEB_VAPID_SUBJECT` | VAPID subject (`mailto:` or URL) | `mailto:admin@example.com` |

> **Tip:** You can generate a VAPID key pair using `npx web-push generate-vapid-keys`.

Set the environment variables and start the Spring Boot server from the repository root:

**Windows (PowerShell):**
```powershell
$env:MongoDB_URL="mongodb://localhost:27017/InternshipMakemytrip"
$env:WEB_VAPID_PUBLIC_KEY="your-public-key"
$env:WEB_VAPID_PRIVATE_KEY="your-private-key"
$env:WEB_VAPID_SUBJECT="mailto:admin@example.com"

.\mvnw.cmd spring-boot:run
```

**macOS / Linux:**
```bash
export MongoDB_URL="mongodb://localhost:27017/InternshipMakemytrip"
export WEB_VAPID_PUBLIC_KEY="your-public-key"
export WEB_VAPID_PRIVATE_KEY="your-private-key"
export WEB_VAPID_SUBJECT="mailto:admin@example.com"

./mvnw spring-boot:run
```

The backend API will be available at `http://localhost:8081`.

---

### 2. Frontend Configuration & Startup (Next.js)

1. Navigate to the frontend directory and create `.env.local` from the example file:

   ```bash
   cd makemytour
   cp .env.example .env.local
   ```

2. Verify `makemytour/.env.local` points to your backend URL (defaults to `http://localhost:8081` if omitted):

   ```env
   NEXT_PUBLIC_BACKEND_URL=http://localhost:8081
   ```

3. Install dependencies and start the development server:

   ```bash
   npm install
   npm run dev
   ```

4. Open [http://localhost:3000](http://localhost:3000) in your browser.

---

## Docker Support

You can build and run the Spring Boot backend in a container using the included `Dockerfile`:

```bash
docker build -t makemytrip-backend .
docker run -p 8081:8081 \
  -e MongoDB_URL="mongodb://host.docker.internal:27017/InternshipMakemytrip" \
  -e WEB_VAPID_PUBLIC_KEY="your-public-key" \
  -e WEB_VAPID_PRIVATE_KEY="your-private-key" \
  -e WEB_VAPID_SUBJECT="mailto:admin@example.com" \
  makemytrip-backend
```

---

## API Overview

The backend exposes REST and SSE endpoints across the following domains (base URL `http://localhost:8081`):

| Domain | Base Path(s) | Key Capabilities |
|---|---|---|
| **Users** | `/user`, `/api/user` | Login, signup, lookup by email/ID, profile edit |
| **Flights & Hotels** | `/flight`, `/hotel`, `/api/flights`, `/api/hotels` | Browse and retrieve flight & hotel listings |
| **Bookings** | `/booking`, `/api/bookings` | Book flights/hotels, fetch user bookings |
| **Admin** | `/admin`, `/api/admin` | Manage users, create/update flights and hotels |
| **Flight Status** | `/api/flight-status` | Live radar search, watchlist, SSE stream (`/stream`), simulations |
| **Dynamic Pricing** | `/api/pricing` | Price calculation, competitor comparison, history, freeze/lock, coupons, SSE |
| **Selections & 3D** | `/api/selection` | Seat maps, seat/room reserve & release, 3D showcase rooms, preferences, SSE |
| **Recommendations** | `/api/recommendations` | Personalized recommendations, feedback, seeding, SSE |
| **Reviews** | `/api/reviews` | Create/list reviews, replies, helpful votes, flagging, photo upload, moderation, SSE |
| **Refunds** | `/refund`, `/api/refunds` | Refund calculation, cancel & request, status tracking, admin updates, SSE |
| **Notifications** | `/api/notifications` | In-app notifications, mark read, VAPID key & push subscriptions, SSE |
| **Home Content** | `/api/home-content` | Retrieve and update homepage content |

---

## Testing

### Backend Tests (JUnit & Spring Boot Test)

Backend tests use `src/test/resources/application-test.properties` (configured for `mongodb://localhost:27017/InternshipMakemytripTest`). Ensure MongoDB is running locally, then run:

```bash
# macOS / Linux
./mvnw test

# Windows
.\mvnw.cmd test
```

### API, Browser (Playwright) & Load Tests

Make sure both the backend (`8081`) and frontend (`3000`) are running, then run tests from the `makemytour/` directory (or directly via Node from the root):

```bash
cd makemytour

npm run test:api       # API endpoint & concurrency tests
npm run test:browser   # Playwright browser E2E specs
npm run test:e2e       # All API + browser tests
npm run test:load      # Load tests
```

---

## Additional Documentation

- See [CONFIGURATION_GUIDE.md](./CONFIGURATION_GUIDE.md) for additional setup notes and Live Flight Status endpoint details.
