# Frontend — espacio reservado

Este directorio está reservado para el cliente **React + Vite + npm**.

El frontend todavía **no fue generado**: según lo acordado, se incorpora
manualmente más adelante. Este archivo existe para que Git conserve la carpeta.

## Decisiones ya tomadas

| Tema | Elección |
| --- | --- |
| Build tool | Vite |
| Gestor de paquetes | npm |
| Lenguaje | TypeScript |
| Puerto dev | `5173` (configurado en `.env` de la raíz) |
| Backend | `http://localhost:8080/api` |

## Estructura prevista

```
frontend/
├── package.json
├── vite.config.ts          # proxy /api -> http://localhost:8080
├── tsconfig.json
├── index.html
├── .env.example
└── src/
    ├── main.tsx
    ├── App.tsx
    ├── api/                 # cliente HTTP (fetch/axios) + tipos
    ├── components/          # componentes reutilizables
    ├── features/            # un módulo por dominio
    ├── pages/               # rutas
    ├── hooks/
    ├── contexts/            # AuthContext, NotificationContext...
    ├── lib/
    └── styles/
```

