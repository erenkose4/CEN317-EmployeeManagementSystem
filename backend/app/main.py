from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.core.config import settings
from app.api.auth import router as auth_router
from app.api.dashboard import router as dashboard_router
from app.api.departments import router as departments_router
from app.api.employees import router as employees_router
from app.api.leave_requests import router as leave_requests_router
from app.api.notification import router as notification_router
from app.api.performance import router as performance_router
from app.api.history import router as history_router
from app.api.holidays import router as holidays_router
from app.api.leave_grants import router as leave_grants_router
from app.api.reports import router as reports_router

app = FastAPI(
    title=settings.PROJECT_NAME,
    version="1.0.0",
)

# Frontend entegrasyonu için CORS ayarı
app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:3000", "http://127.0.0.1:3000"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Router'ları ekle
app.include_router(auth_router)
app.include_router(dashboard_router)
app.include_router(employees_router)
app.include_router(departments_router)
app.include_router(leave_requests_router)
app.include_router(notification_router)
app.include_router(performance_router)
app.include_router(history_router)
app.include_router(holidays_router)
app.include_router(leave_grants_router)
app.include_router(reports_router)

@app.get("/")
def root():
    return {"message": "Employee Management API aktif!", "docs": "/docs"}
