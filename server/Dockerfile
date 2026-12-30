FROM node:22-alpine AS dashboard
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY admin admin
RUN npm run build

FROM node:22-alpine
ENV NODE_ENV=production
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund
COPY src src
COPY migrations migrations
COPY scripts scripts
COPY --from=dashboard /app/admin/dist admin/dist
USER node
CMD ["node", "src/main.ts"]
