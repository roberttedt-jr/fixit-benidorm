# FixIt Benidorm

Aplicación Android nativa en Kotlin para reportar, localizar en el mapa y hacer seguimiento de incidencias urbanas en Benidorm.

## Capturas

| Inicio de sesión | Mapa de Benidorm | Modo oscuro |
| :---: | :---: | :---: |
| ![Login](docs/capturas_tfg/Figura_01_Login_Marca_Intempo_Paula.png) | ![Mapa claro](docs/capturas_tfg/Figura_04_Mapa_Benidorm_Modo_Claro.png) | ![Mapa oscuro](docs/capturas_tfg/Figura_05_Mapa_Benidorm_Modo_Oscuro_Cartografia_Nocturna.png) |

| Selección en mapa | Formulario con foto | Listado de incidencias |
| :---: | :---: | :---: |
| ![Selección en mapa](docs/capturas_tfg/Figura_07_Seleccion_Punto_Temporal_Reportar_Aqui.png) | ![Formulario](docs/capturas_tfg/Figura_11_Formulario_Previsualizacion_Fotografia_Adjunta.png) | ![Listado](docs/capturas_tfg/Figura_14_Listado_Incidencias_Iconos_Categoria_Claro.png) |

El resto de capturas se encuentran en [`docs/capturas_tfg/`](docs/capturas_tfg/).

## Funcionalidades

- **Mapa interactivo de Benidorm (Google Maps SDK):** visualización de incidencias geolocalizadas, estilos personalizados para modo claro y oscuro, conservación de cámara al rotar y selección directa de punto sobre el mapa (*Reportar aquí*).
- **Creación de incidencias con fotografía:** formulario con título, categoría, zona, prioridad, descripción y foto opcional seleccionada mediante `PickVisualMedia`. Las imágenes se normalizan (EXIF, redimensionado y compresión JPEG) y se almacenan en `filesDir` sincronizadas con la transacción de Room.
- **Control de acceso por roles:**
  - `VECINO`: crea incidencias sobre el mapa y consulta las suyas.
  - `TECNICO`: gestiona incidencias asignadas y avanza su estado hasta la resolución.
  - `ADMINISTRADOR`: revisa, asigna o rechaza incidencias y consulta estadísticas.
- **Persistencia local en Room (v2):** base de datos SQLite con 8 tablas (`usuario`, `tecnico`, `categoria`, `zona`, `incidencia`, `foto`, `comentario`, `cambio_estado`), migración `1 -> 2` para coordenadas y contraseñas almacenadas con `PBKDF2WithHmacSHA256`.
- **Modo claro y oscuro:** soporte de tema *Sistema / Claro / Oscuro* con Material 3 y tipografía Inter.

## Tecnologías

- Kotlin 2.1.0 · Android SDK (`minSdk 26`, `targetSdk 35`)
- Arquitectura MVVM + Repository Pattern + `AppContainer`
- XML + ViewBinding + Material Components 3 + Navigation Component (SafeArgs)
- Room 2.6.1 + Coroutines / `StateFlow` + `SavedStateHandle`
- Google Maps SDK for Android 19.0.0
- JUnit 4 + AndroidX Test + Room Testing

## Configuración y ejecución

1. Clona el repositorio y ábrelo en Android Studio (JDK 17+).
2. Crea o edita `local.properties` en la raíz usando [`local.properties.example`](local.properties.example) como referencia:

```properties
sdk.dir=RUTA_A_TU_ANDROID_SDK
MAPS_API_KEY=TU_CLAVE_MAPS_SDK_FOR_ANDROID
```

> Sin `MAPS_API_KEY` la app compila y ejecuta los tests igualmente, mostrando un aviso en la vista del mapa.

3. Comandos Gradle:

```bash
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
./gradlew assembleDebug
```

## Cuentas de prueba precargadas

En la primera ejecución `DatabaseSeeder` crea los datos iniciales (categorías, zonas de Benidorm, incidencias de ejemplo y usuarios):

| Rol | Usuario | Correo | Contraseña |
| :--- | :--- | :--- | :--- |
| Vecino | Paula Fernández | `paula.fernandez@example.com` | `Vecino123!` |
| Vecino | Carlos Ruiz | `carlos.ruiz@example.com` | `Vecino123!` |
| Técnico | Laura Martínez | `laura.martinez@fixit.es` | `Tecnico123!` |
| Técnico | Javier Pérez | `javier.perez@fixit.es` | `Tecnico123!` |
| Administrador | Administración FixIt | `admin@fixit.es` | `Admin123!` |
