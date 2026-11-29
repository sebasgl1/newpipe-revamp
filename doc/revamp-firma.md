# NewPipe Revamp: llave de firma en los Secrets de GitHub

Hoy la llave con la que se firma el APK (`app/revamp.jks`) y su contraseña están dentro del
repositorio. Funciona, pero cualquiera con acceso al repositorio podría firmar un APK que tu
teléfono aceptaría como actualización. Esta guía la pasa a los **Secrets** de GitHub.

> Importante: hay que subir **la misma llave**. Si se crea una nueva, Android no deja instalar
> el APK encima del que ya tienes (habría que desinstalar y se perdería el historial).

## 1. Subir la llave como Secret

En el repositorio: **Settings → Secrets and variables → Actions → New repository secret**.
Crea estos cuatro:

| Nombre | Valor |
| --- | --- |
| `REVAMP_KEYSTORE_BASE64` | el archivo `app/revamp.jks` en base64 (ver abajo) |
| `REVAMP_KEYSTORE_PASSWORD` | `newpiperevamp` (o la nueva, si la cambias en el paso 3) |
| `REVAMP_KEY_ALIAS` | `revamp` |
| `REVAMP_KEY_PASSWORD` | `newpiperevamp` (o la nueva) |

Para sacar el base64 del archivo:

- Linux / macOS: `base64 -w0 app/revamp.jks` (en macOS: `base64 -i app/revamp.jks`)
- Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("app\revamp.jks"))`

Copia todo el texto que sale y pégalo como valor de `REVAMP_KEYSTORE_BASE64`.

La próxima compilación dirá «Firma: desde Secrets» en el paso *Preparar firma*.

## 2. Quitar la llave del repositorio

Cuando una compilación ya haya salido bien con los Secrets, borra `app/revamp.jks` del
repositorio y guarda una copia en un lugar seguro (sin ella no se pueden publicar
actualizaciones). Ojo: el archivo sigue en el historial de git; si el repositorio llegara a
ser público, conviene limpiar ese historial.

## 3. (Opcional) Cambiar la contraseña

Cambiar la contraseña **no** cambia la llave, así que las actualizaciones siguen instalándose:

```
keytool -storepasswd -keystore revamp.jks
keytool -keypasswd -alias revamp -keystore revamp.jks
```

Después actualiza los Secrets `REVAMP_KEYSTORE_BASE64`, `REVAMP_KEYSTORE_PASSWORD` y
`REVAMP_KEY_PASSWORD`.

Si no hay Secrets, la compilación sigue usando `app/revamp.jks` como hasta ahora.
