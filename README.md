# DeepNote

Aplicación Android real, estilo HiNoter, hecha con nuestra propia marca **DeepNote**.
Graba notas de voz, las transcribe con IA y genera resumen, puntos clave, decisiones y tareas.

> No copia la marca, el código ni los recursos de HiNoter. Es un proyecto propio
> de Neftali Hernandez Lozano, con fines de portafolio y uso personal.

## Qué hace

- **Grabar audio** con el micrófono (MediaRecorder, formato M4A/AAC).
- **Modos de grabación**: Reunión, Personal y Llamada (altavoz). El modo
  se guarda como categoría de la nota y se puede cambiar incluso mientras
  se graba.
- **Clasificar audios**: filtros por categoría en "Mi audio" (Todas / Reunión /
  Personal / Llamada) y cambio de categoría desde el detalle de la nota.
  Reunión y Llamada se transcriben dividiendo a las personas; Personal no.
- **Transcripción automática**: interruptor en la pantalla de grabar; si está
  apagado, la nota solo se guarda y se transcribe después desde el detalle.
- **Pausa en la grabación**: la píldora negra del temporizador permite pausar y
  reanudar sin perder lo grabado.
- **Importar audio** MP3, WAV o M4A desde el teléfono.
- **Respaldo manual** en Ajustes: exporta un ZIP con todas las notas y audios
  (eliges dónde guardarlo: Google Drive, Dropbox, etc. desde el selector del
  sistema) y restaura desde ese ZIP.
- **Sincronización automática con Google Drive** en Ajustes: al activarla e
  iniciar sesión con Google, el respaldo automático se sube solo a la carpeta
  de datos de la app en Drive después de cada nota transcrita. Requiere
  configurar UNA SOLA VEZ la credencial OAuth en Google Cloud (ver la sección
  de abajo); sin ella, el inicio de sesión muestra el error y la
  sincronización queda apagada.
- **Exportar todo en PDF** en Ajustes: un solo PDF con todas las notas
  (título, fecha, categoría, resumen y transcripción de cada una).
- **Transcribir con IA** usando OpenAI gpt-transcribe (idioma español; whisper-1 se retira el 26 feb 2027).
- **Resumir con IA** usando `gpt-4o-mini`: resumen, puntos clave, decisiones y tareas.
- **Buscar** notas por palabra clave (título, transcripción o resumen).
- **Detalle de nota**: resumen, puntos, decisiones, tareas, transcripción y reproducción del audio.
- **Exportar** la nota como TXT para compartir.
- **Grabar llamadas**: Android no permite capturar el audio de la llamada
  directamente (fuente VOICE_CALL bloqueada en Android 9+). El modo "Llamada
  (altavoz)" graba con el micrófono mientras la llamada está en altavoz y lo
  dice así en la pantalla, sin prometer grabar ambos lados.
- **Dictado rápido sin clave**: transcribe en vivo con el reconocedor de voz de Android
  (sin resumen por IA). Útil si aún no tienes clave de OpenAI.
- **Ajustes**: tu clave de OpenAI se guarda solo en el teléfono, cifrada con
  EncryptedSharedPreferences. Nunca se escribe en el código ni se sube al repositorio.

## Stack

- Kotlin + Jetpack Compose + Material 3 (claro/oscuro según el sistema)
- Room (base de datos local de notas)
- Retrofit + OkHttp + Gson (llamadas a la API de OpenAI)
- Navigation Compose
- minSdk 26, targetSdk 36, compileSdk 36 (Android 16, API 36)
- Paquete: `com.nefto.notavozia`

## Estructura

```
app/src/main/java/com/nefto/notavozia/
├── MainActivity.kt            # Navegación: lista, grabar, detalle, ajustes
├── data/
│   ├── Note.kt                # Entidad Room + DAO
│   ├── AppDatabase.kt         # Base de datos Room
│   ├── ApiKeyStore.kt         # Clave cifrada (EncryptedSharedPreferences)
│   ├── OpenAiService.kt       # gpt-transcribe + Chat Completions (Retrofit)
│   ├── AudioRecorder.kt       # MediaRecorder (con pausa/reanudación)
│   ├── BackupManager.kt       # Respaldo ZIP (notas JSON + audios) vía SAF
│   ├── DriveSyncManager.kt    # Sincronización del ZIP con Google Drive (appDataFolder)
│   ├── NotePdfExporter.kt     # PDF de una nota y PDF con todas las notas
│   ├── SpeechTranscriber.kt   # Dictado en vivo sin clave (SpeechRecognizer)
│   └── NotesRepository.kt     # Flujo nota -> transcripción -> resumen
├── viewmodel/
│   ├── NotesViewModel.kt      # Lista + búsqueda + eliminar
│   ├── RecordViewModel.kt     # Grabar / importar / procesar / dictar
│   ├── NoteDetailViewModel.kt # Cargar una nota por id
│   └── SettingsViewModel.kt   # Guardar / borrar clave
└── ui/
    ├── theme/Theme.kt
    └── screens/
        ├── NotesListScreen.kt
        ├── RecordScreen.kt
        ├── NoteDetailScreen.kt
        └── SettingsScreen.kt
```

## Cómo abrirlo en Android Studio

1. Abre Android Studio (versión reciente, p. ej. Ladybug o posterior).
2. **File > Open** y elige la carpeta `nota-voz-ia-android`.
3. Deja que Gradle sincronice y descargue el SDK de Android 36 si falta.
4. Conecta tu teléfono Infinix Note 60 Pro por USB con depuración USB activada,
   o usa un emulador con API 36, y pulsa **Run**.

## Cómo compilar el APK

```bash
cd nota-voz-ia-android
./gradlew assembleDebug
```

El APK queda en:

```
app/build/outputs/apk/debug/app-debug.apk
```

Pásalo al teléfono e instálalo (permite "instalar apps desconocidas" para ese archivo).

## Cómo conseguir la clave de OpenAI

1. Crea una cuenta en <https://platform.openai.com>
2. En **API keys**, crea una clave nueva.
3. Recarga saldo (prepago) en tu cuenta.
4. En la app, ve a **Ajustes**, pega la clave y guarda.

Sin clave, la app graba e importa audios y los guarda, pero no puede transcribir
ni resumir con IA: al intentarlo muestra el mensaje "Necesitas una clave de OpenAI".

## Sincronización automática con Google Drive (una sola vez en Google Cloud)

La sincronización sube el ZIP del respaldo automático a la **carpeta de datos
de la app en Drive (`appDataFolder`)**: una carpeta oculta que solo DeepNote
puede ver; no aparece en tu lista de archivos de Drive, pero sí ocupa espacio
de tu cuenta. La app solo pide el alcance `drive.appdata`: no puede ver ni
tocar ningún otro archivo de tu Drive.

> **Honesto: sin estos pasos, el inicio de sesión NO funciona.** Google
> rechaza el inicio de sesión si la app no está registrada en Google Cloud.
> Hasta que no se complete esta configuración, al activar el interruptor en
> Ajustes verás el error exacto (código 10) y la sincronización quedará
> apagada. No hay nada que instalar en el teléfono: todo se hace en la web.

### Pasos (una sola vez)

1. Entra a <https://console.cloud.google.com> con tu cuenta de Google y crea
   un proyecto nuevo (p. ej. con el nombre `DeepNote`). Si ya tienes un
   proyecto, puedes usar ese.
2. En el menú **APIs y servicios > Biblioteca**, busca **Google Drive API** y
   pulsa **Habilitar**.
3. En **APIs y servicios > Pantalla de consentimiento de OAuth**:
   - Tipo de usuario: **Externo**.
   - Rellena el nombre de la app (`DeepNote`), el correo de asistencia (el
     tuyo) y guarda.
   - En **Público objetivo** (o **Test users**), añade tu propia cuenta de
     Gmail: mientras la app esté en modo de pruebas, solo las cuentas
     añadidas aquí pueden iniciar sesión.
   - En **Permisos** (scopes), añade el alcance
     `https://www.googleapis.com/auth/drive.appdata` (escríbelo a mano en
     «Añadir manualmente» si no aparece en la lista).
4. En **APIs y servicios > Credenciales > Crear credenciales > ID de cliente
   de OAuth**:
   - Tipo de aplicación: **Android**.
   - Nombre: `DeepNote Android` (o el que quieras).
   - Nombre del paquete: `com.nefto.notavozia`
   - Huella digital SHA-1: la de la app (ver «Cómo obtener el SHA-1» abajo).
     Usa la del certificado **debug** para el APK de depuración; si más
     adelante firmas el APK de release con otra clave, crea otra credencial
     Android con el SHA-1 de esa clave.
   - Pulsa **Crear**.
5. **Solo si el inicio de sesión falla con el código 10** después del paso 4:
   este proyecto no usa `google-services.json` ni Firebase, así que Google
   puede pedir además un ID de cliente web. En ese caso, en la misma pantalla
   de **Credenciales**, crea otra credencial **ID de cliente de OAuth** de tipo
   **Aplicación web**, copia su **ID de cliente** (termina en
   `.apps.googleusercontent.com`) y pégalo en el archivo
   `app/src/main/java/com/nefto/notavozia/data/DriveSyncManager.kt`, en la
   constante `WEB_CLIENT_ID` (ahora está vacía). Vuelve a compilar. Nunca
   pegues ahí el «secreto de cliente»: solo el ID de cliente.
6. En la app, ve a **Ajustes > Sincronización con Google Drive**, activa el
   interruptor e inicia sesión con la misma cuenta de Gmail que añadiste
   como usuario de prueba. Si todo está bien, verás «Conectado como …» y el
   botón **Sincronizar ahora** subirá el respaldo.

### Cómo obtener el SHA-1

- **En Android Studio:** abre el panel de Gradle (a la derecha), ve a
  `app > Tasks > android > signingReport` y ejecútalo. En la salida, copia
  el **SHA-1** de la variante `debug`.
- **En terminal** (con el keystore de depuración, la contraseña es
  `android`):
  ```bash
  keytool -list -v -keystore ~/.android/debug.keystore \
    -alias androiddebugkey -storepass android -keypass android
  ```
  Copia el valor de **SHA1**.
- Para el APK de release, usa el mismo comando con tu keystore de release,
  su alias y sus contraseñas.

## Costos

gpt-transcribe y `gpt-4o-mini` son de **pago por uso**: OpenAI cobra por minuto transcrito
y por texto procesado. Los precios los fija OpenAI y pueden cambiar; consúltalos
en su página de precios antes de usarla mucho. Tú pagas directamente a OpenAI.
Esta app no cobra nada.

## Privacidad

- Pide permiso antes de grabar a otras personas.
- El audio **solo se envía a OpenAI cuando tú pulsas transcribir** (o al terminar
  una grabación/importación con clave configurada).
- Las notas y los audios quedan guardados en tu teléfono (base Room + archivos
  en el almacenamiento interno de la app).
- La clave de API queda cifrada en el teléfono y no sale de él salvo para
  autenticar las llamadas a OpenAI.

## Estado de verificación (honesto)

- **El APK NO se compiló en esta máquina.** No hay un APK para descargar ni un enlace de descarga.
- Lo que SÍ se hizo aquí el 28 nov 2026:
  - Se instaló JDK 17 (Temurin 17.0.21.1) y Gradle 8.11.1.
  - Se instaló el Android SDK 36 por descarga directa: `platforms;android-36`
    (`platform-36_r02.zip`), `build-tools;36.0.0` (`build-tools_r36_linux.zip`) y
    `platform-tools` (`platform-tools_r37.0.3-linux.zip`), con las licencias aceptadas.
  - Se descargaron los archivos oficiales del Gradle Wrapper 8.11.1 (`gradlew` y
    `gradle/wrapper/gradle-wrapper.jar`) desde el repositorio de Gradle.
  - Se revisó el código a mano: sintaxis Kotlin, imports, archivos Gradle,
    manifiesto y recursos. Los 8 archivos XML están bien formados y los 17 archivos
    Kotlin tienen llaves y paréntesis balanceados (verificado con script).
- **Por qué no se pudo compilar aquí:** el daemon de Gradle arranca, pero la
  comunicación cliente-daemon por loopback falla siempre en esta máquina virtual
  con `Could not receive a message from the daemon` / `Unexpected type tag 109`,
  incluso para un simple `gradle help`, con distintos valores de memoria y con
  IPv4 forzado. Es un problema del entorno de esta VM, no del proyecto.
- **Qué falta para tener el APK:** abrir el proyecto en Android Studio en una PC
  (la de Nefto o cualquiera con Android Studio) y correr `./gradlew assembleDebug`
  o pulsar Run. Android Studio genera su propio `local.properties` con la ruta
  de su SDK; este proyecto no incluye ese archivo a propósito.
- **Grupo D (sincronización con Drive y exportar todo en PDF) tampoco se
  compiló aquí:** el código se revisó a mano (llaves y paréntesis balanceados,
  imports y símbolos nuevos verificados con grep), pero el inicio de sesión
  con Google NO se pudo probar en esta máquina: además de no compilar Gradle,
  no hay credencial OAuth en Google Cloud ni teléfono con la app instalada.
  La primera compilación en Android Studio dirá si `play-services-auth`
  resuelve bien; y el primer inicio de sesión real dirá si la configuración
  de Google Cloud está completa (si falta, Ajustes muestra el error exacto).
- Si al compilar aparece un error, copia el mensaje exacto: casi siempre es falta
  del SDK 36 o de JDK 17, que se resuelven desde el SDK Manager de Android Studio.

## Próximos pasos sugeridos

1. Diarización real (quién habla) con marcas de tiempo por segmento (v2, con AssemblyAI).
2. Transcripción en vivo mientras se graba.
3. Modo sin conexión con un modelo Whisper local (más pesado, solo en teléfonos potentes).
