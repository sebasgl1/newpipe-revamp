# NewPipe Revamp: llave de firma

El APK se firma siempre con la misma llave, para que cada versión nueva se instale encima de
la anterior.

- La llave va **cifrada** en `app/revamp-signing.jks.enc` (AES-256, contraseña aleatoria
  larga). Sin la contraseña no sirve de nada, así que puede estar en un repositorio público.
- La contraseña está **solo** en el Secret de GitHub `REVAMP_SIGNING_PASSWORD`. La compilación
  la usa para descifrar la llave y firmar. Si el Secret falta, la compilación se detiene y no
  publica nada.
- La llave anterior (`app/revamp.jks`, que estuvo visible en el repositorio) ya no se usa.

## Crear o cambiar el Secret

En el repositorio: **Settings → Secrets and variables → Actions → New repository secret**

- Name: `REVAMP_SIGNING_PASSWORD`
- Secret: la contraseña de la llave

## Copia de seguridad

Guarda la contraseña (y si quieres el archivo `revamp-2026.jks` sin cifrar) en un lugar seguro,
por ejemplo un gestor de contraseñas. Si se pierde la contraseña, no se pueden publicar más
actualizaciones que se instalen encima: habría que crear otra llave y reinstalar la app.

Para descifrar la llave a mano:

```
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -in app/revamp-signing.jks.enc -out revamp.jks
```

## Compilar en el PC

Sin la llave, `assembleRelease` firma con la llave de depuración (sirve para probar, pero no se
instala encima de la versión publicada). Para firmar igual que en GitHub, descifra la llave y
define antes de compilar:

```
REVAMP_KEYSTORE_FILE=/ruta/a/revamp.jks
REVAMP_KEYSTORE_PASSWORD=la-contraseña
```
