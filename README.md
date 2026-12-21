# 💰 ExpenseTracker-Pro

### Smart Expense Management & Personal Finance Assistant

🚧 **Project Status: Deployment Phase — AWS Deployment in Progress**

ExpenseTracker-Pro is a full-stack expense management application designed to help individuals and groups track spending, manage budgets, split expenses, and understand their financial habits.

The core application development and production deployment preparation are complete. The project is currently moving toward cloud deployment, with AWS EC2, AWS RDS PostgreSQL, and Vercel as the planned infrastructure.

### Current Project Status

- ✅ Core application development
- ✅ Backend and frontend integration
- ✅ Authentication and authorization
- ✅ Docker containerization
- ✅ Production backend configuration
- ✅ Vercel deployment preparation
- ✅ Production Docker configuration for AWS
- 🔄 AWS cloud deployment preparation
- ⏳ AWS infrastructure provisioning
- ⏳ Production deployment and launch

---

## 🚀 Features

### 📊 Personal Expense Management
- Add, edit, and delete personal expenses.
- Organize expenses by category.
- Track spending and view expense history.
- Monitor financial activity through a dashboard.

### 💳 Budget Management
- Create and manage monthly budgets.
- Monitor spending against allocated budgets.
- Receive notifications when spending exceeds budget thresholds.

### 👥 Group Expense Management
- Create groups and manage members.
- Add shared expenses.
- Automatically split expenses among group members.
- Redistribute shares when allocations change.
- Track paid and pending amounts.

### 🤝 Settlement Management
- Calculate balances between group members.
- Identify who owes whom.
- Track payment status.
- Maintain settlement history.

### 🤖 AI-Powered Finance Assistant
- Analyze personal spending patterns.
- Generate financial insights.
- Identify spending trends.
- Provide suggestions for better expense management.
- Uses Ollama with the Llama 3.2 model.

### 🔔 Notifications
- Receive notifications for relevant financial activities.
- Get budget-related alerts.
- Stay informed about group expense updates.

### 🎨 User Experience
- Responsive React interface.
- Dark mode support.
- JWT-based authentication.
- Dashboard with financial summaries.

---

## 🛠️ Technology Stack

### Frontend
- React.js
- JavaScript
- Vite
- Axios
- CSS

### Backend
- Java 21
- Spring Boot 4
- Spring Security
- Spring Data JPA
- Hibernate
- JWT Authentication
- Spring AI

### Database
- PostgreSQL

### AI Integration
- Ollama
- Llama 3.2

### DevOps & Deployment
- Docker
- Docker Compose
- Nginx
- AWS EC2 (planned)
- AWS RDS (planned)
- Vercel (planned)
- Caddy (planned)

---

## 🏗️ Project Architecture

```text
ExpenseTracker-Pro
│
├── expense-tracker-frontend/
│   ├── src/
│   ├── public/
│   ├── Dockerfile
│   └── package.json
│
├── expense-tracker-backend/
│   └── expense-tracker-backend/
│       ├── src/
│       ├── pom.xml
│       └── Dockerfile
│
├── docker-compose.yml
├── docker-compose.prod.yml
├── Caddyfile
├── .env.example
└── .env.prod.example
```

---

## ⚙️ Running the Project Locally

### Prerequisites

Make sure you have installed:

- Java 21
- Node.js and npm
- Docker Desktop
- PostgreSQL (if running the database outside Docker)

### Option 1: Using Docker Compose

**1. Clone the repository**

```bash
git clone https://github.com/Harshpendke/ExpenseTracker-Pro.git
```

**2. Navigate into the project**

```bash
cd ExpenseTracker-Pro
```

**3. Create your environment file**

Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Configure the required environment variables in `.env`. Never commit real credentials or secrets.

**4. Start the application**

```bash
docker compose up -d --build
```

**5. Access the application**

| Service | URL |
|---|---|
| Frontend | http://localhost:3000 |
| Backend | http://localhost:8081 |
| PostgreSQL | localhost:5432 |

---

## 🔐 Security

- JWT-based authentication.
- Protected API endpoints.
- Centralized CORS configuration.
- Environment-based database credentials.
- Environment-based JWT signing secret.
- Production configuration separated from local development.
- Sensitive environment files excluded from Git.

Never commit `.env`, `.env.prod`, database passwords, or JWT secrets.

---

## ☁️ Deployment Architecture

The project is currently being prepared for deployment using the following architecture:

```text
                 Users
                   |
                   v
             Vercel Frontend
                   |
                 HTTPS
                   |
                   v
              AWS EC2
                Caddy
                   |
                   v
          Spring Boot Backend
               /       \
              /         \
             v           v
        AWS RDS       Ollama
       PostgreSQL    Llama 3.2
```

### Planned Infrastructure

| Service | Purpose |
|---|---|
| Vercel | Frontend hosting |
| AWS EC2 | Backend and Ollama hosting |
| AWS RDS | Managed PostgreSQL database |
| Caddy | HTTPS reverse proxy |
| DuckDNS | Free backend subdomain |

**Deployment progress:**
- Production Docker configuration completed.
- Backend production configuration completed.
- Frontend Vercel configuration completed.
- AWS learning and infrastructure planning underway.
- Actual AWS provisioning and deployment pending.

---

## 🎯 Project Goals

This project demonstrates practical full-stack development skills, including:

- REST API development.
- Frontend and backend integration.
- Authentication and authorization.
- Relational database management.
- Docker containerization.
- AI integration.
- Group expense and settlement logic.
- Cloud deployment preparation.

---

## 👨‍💻 Developer

**Harsh Satish Pendke**

Full Stack Developer | Java | Spring Boot | React

GitHub: [@Harshpendke](https://github.com/Harshpendke)

---

⭐ If you find this project interesting, consider giving the repository a star!
