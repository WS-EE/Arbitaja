# production stage
FROM nginx:1.30.9-alpine
COPY --chmod=755 19-backend.envsh /docker-entrypoint.d/
COPY dev/nginx.conf /etc/nginx/templates/default.conf.template
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
