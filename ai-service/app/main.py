import hmac
import os
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from app.routes.matching_routes import router as matching_router
from app.routes.career_routes import router as career_router

GATEWAY_INTERNAL_SECRET = os.getenv("GATEWAY_INTERNAL_SECRET", "").strip()
VALID_ROLES = {"STUDENT", "ALUMNI", "ADMIN"}

app = FastAPI(
    title="AlumniConnect Mentorship AI & Career Analytics Service",
    description="ML-based mentorship recommendation engine and AI Career Analytics / Placement prediction module.",
    version="1.0.0"
)


@app.middleware("http")
async def verify_gateway_and_role(request: Request, call_next):
    path = request.url.path
    if request.method == "OPTIONS" or path == "/" or path == "/health":
        return await call_next(request)

    provided_secret = request.headers.get("X-Gateway-Secret", "")
    if not GATEWAY_INTERNAL_SECRET or not hmac.compare_digest(provided_secret, GATEWAY_INTERNAL_SECRET):
        return JSONResponse(
            status_code=401,
            content={"error": "Unauthorized", "message": "Direct microservice access is not allowed."},
        )

    is_internal = request.headers.get("X-Internal-Service", "").lower() == "true"
    if not is_internal:
        role = request.headers.get("X-User-Role", "").strip().upper()
        if role not in VALID_ROLES:
            return JSONResponse(
                status_code=401,
                content={"error": "Unauthorized", "message": "Missing or invalid authenticated user role."},
            )
        if (path.startswith("/ai/career") or path.startswith("/career")) and role != "ADMIN":
            return JSONResponse(
                status_code=403,
                content={"error": "Forbidden", "message": f"Access denied for role: {role}"},
            )

    return await call_next(request)


app.include_router(matching_router)
app.include_router(career_router)


@app.get("/")
def root():
    return {
        "status": "online",
        "service": "AlumniConnect AI Service",
        "version": "1.0.0",
        "docs": "/docs"
    }
