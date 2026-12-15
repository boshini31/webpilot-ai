FROM mcr.microsoft.com/playwright:v1.49.0-noble

WORKDIR /home/pwuser
RUN npm install playwright@1.49.0

USER pwuser
EXPOSE 3000
CMD ["node_modules/.bin/playwright", "run-server", "--port", "3000", "--host", "0.0.0.0"]