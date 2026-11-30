FROM node:24-alpine

WORKDIR /app
COPY server.js .
ENV PORT=5679
EXPOSE 5679
USER node
CMD ["node", "server.js"]
