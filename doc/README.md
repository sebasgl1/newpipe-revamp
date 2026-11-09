# NewPipe Revamp

**NewPipe** (v0.29.2) con la interfaz inspirada en la **app de YouTube**. Toda la funcionalidad de NewPipe se conserva: sin anuncios, sin cuenta, segundo plano, ventana flotante, descargas, suscripciones locales, historial y playlists.

## Cambios de interfaz
- Colores de YouTube: fondo `#0F0F0F` (oscuro) o blanco (claro), acento rojo `#FF0033`; barra superior del color del fondo en vez de roja.
- Barra de navegación inferior con icono y nombre: **Inicio**, **Suscripciones**, **Canales**, **Tú**.
- Tarjetas de video grandes por defecto: miniatura redondeada, avatar del canal, título, "canal • vistas • fecha" y botón ⋮.
- Página del video: botones tipo "pastilla" en una fila desplazable (Añadir a, Segundo plano, Flotante, Descargar, Compartir…), título en negrita.
- Buscador con campo redondeado.
- Chips de temas arriba de Inicio (Tendencias, Música, Juegos, En vivo…).
- Botón **Suscribirse** junto al canal en la página del video; botón y pestañas del canal estilo YouTube.
- "Me gusta | No me gusta" en una pastilla y tarjeta de **Comentarios** con el primer comentario bajo el video.
- Reproductor con barra roja y botones centrales en círculos translúcidos.

## Descargar
Cada push a `main` compila el APK en GitHub Actions y lo publica en la release **latest**:
`https://github.com/sebasgl1/newpipe-revamp/releases/download/latest/NewPipe-Revamp.apk`

Paquete `org.schabi.newpipe.revamp`: se instala al lado del NewPipe oficial.

## Licencia
GPLv3, como NewPipe. Basado en https://github.com/TeamNewPipe/NewPipe
