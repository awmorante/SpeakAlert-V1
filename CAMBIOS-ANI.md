# Cambios en la rama ani/mod1

Identificación: color principal naranja, nombre "SpeakAlert Ani 1", versionName 2.0.50-ani1 (solo en el build debug).
El color se cambió en ui/theme/Color.kt (la interfaz Compose no toma los colores de colors.xml).
El build debug usa el ID com.ghostgramlabs.speakalert.ani: se instala al lado de la app actual, sin pisarla.
Los recordatorios no se copian solos entre las dos apps.

Corrección: en automation.json, una tarea que fallaba al ejecutarse (ej. fecha pasada) cortaba las siguientes.
Ahora se ejecutan las demás y el estado lista las que fallaron.

Prueba: docs/automation.prueba.json (renombrar a automation.json; si las fechas ya pasaron, actualizarlas).

Pendiente:
- Firma fija para el APK debug: cada corrida de GitHub Actions firma con una clave nueva, así que para
  actualizar hay que desinstalar la versión anterior (se pierden los datos).
- Sin soporte en la app: horarios de silencio, condiciones (pantalla apagada, audio sonando), intents a MacroDroid.

Estado: sin compilar al momento del commit.
