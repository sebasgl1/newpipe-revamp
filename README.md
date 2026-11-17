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
- Reproductor con barra roja, botones centrales en círculos translúcidos y engranaje con Calidad / Velocidad / Subtítulos / Repetir.
- Pestaña **Shorts**: reproductor vertical dentro de la app con la barra de navegación siempre visible; se desliza hacia arriba para pasar al siguiente y cada Short se repite en bucle.
- **Seguir viendo** en Inicio y pantalla **Tú** con historial, accesos a Historial / Descargas / Configuración y playlists.
- Línea "vistas • fecha …más" bajo el título que abre la descripción.
- **Mini reproductor** estilo YouTube: al bajar el video se encoge a la esquina y sigue reproduciéndose, con línea roja de progreso.

## Funciones nuevas
- **Para ti**: recomendaciones locales en Inicio según tus búsquedas recientes y lo que has visto (sin cuenta de Google).
- **SponsorBlock**: salta patrocinios, intros, cierres y recordatorios de suscribirse.
- **Return YouTube Dislike**: muestra el número estimado de "no me gusta".
- **Me gusta local**: 👍 guarda el video en la playlist local "Videos que me gustan".

Ambas integraciones se pueden apagar en Ajustes → Audio y video → NewPipe Revamp.

## Descargar
Cada push a `main` compila el APK en GitHub Actions y lo publica en la release **latest**:
`https://github.com/sebasgl1/newpipe-revamp/releases/download/latest/NewPipe-Revamp.apk`

Paquete `org.schabi.newpipe.revamp`: se instala al lado del NewPipe oficial.

## Licencia
GPLv3, como NewPipe. Basado en https://github.com/TeamNewPipe/NewPipe
