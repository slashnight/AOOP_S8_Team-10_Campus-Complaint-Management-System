# ============================================================================
# CampusResolve — React 18 + Vite Frontend & Nginx Dockerfile (Multi-Stage)
# Build from project root: docker build -f frontend-react/Dockerfile -t campusresolve-frontend .
# ============================================================================

FROM node:20-alpine AS build
WORKDIR /workspace

# Copy package manifests first for layer caching
COPY frontend-react/package.json frontend-react/package-lock.json ./frontend-react/
RUN npm --prefix frontend-react ci

# Copy both React app and shared/role-dedicated Frontend/ HTML dashboards (vite publicDir: '../Frontend')
COPY Frontend ./Frontend
COPY frontend-react ./frontend-react

ARG VITE_API_URL=/api
ENV VITE_API_URL=$VITE_API_URL

RUN npm --prefix frontend-react run build

FROM nginx:1.27-alpine AS runtime
COPY frontend-react/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/frontend-react/dist /usr/share/nginx/html

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -qO- http://localhost/ >/dev/null || exit 1
