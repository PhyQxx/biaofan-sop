# 标帆 SOP PC 前端：构建 → nginx 运行
FROM node:22-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
# 使用 docker 专用的 nginx 配置（/api、/uploads 代理到 backend 服务）
COPY nginx-docker.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html
EXPOSE 8011
