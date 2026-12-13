// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.runtime.Composable
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun PersonalSettingsScreen(
    onClickBack: () -> Unit,
) {
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = "Ajustes personales",
                                        settings = listOf(
            Defaults.KEY_VOICE_SILENCE_TIMEOUT,
            Defaults.KEY_MOVE_PINNED_KEYS,
            Defaults.KEY_FLOATING_EXIT_BUTTON,
            Defaults.KEY_FLOATING_PERSISTENT_POS,
                        Defaults.KEY_FLOATING_FIT_TOOLBAR_KEYS,
            Defaults.KEY_REQUEST_MIC_ON_STARTUP,
            Defaults.KEY_DEDICATED_SUGGESTIONS_ROW,
            Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_HEIGHT,
            Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_COUNT,
            Defaults.KEY_BOTTOM_NAV_BAR_HEIGHT,
            Defaults.KEY_HIDE_PINNED_ON_SUGG,
            Defaults.KEY_HIDE_PINNED_SUGG_COUNT
        )
    )
}






fun createPersonalSettings(context: Context) = listOf(
    Setting(context, Defaults.KEY_VOICE_SILENCE_TIMEOUT, R.string.ime_settings) { setting ->
        SliderPreference(
            name = "Tiempo de apagado automático del micrófono",
            key = setting.key,
            default = Defaults.PREF_VOICE_SILENCE_TIMEOUT,
            description = { seconds ->
                when {
                    seconds <= 0 -> "Desactivado (no se apaga por silencio)"
                    seconds < 60 -> "$seconds segundos"
                    seconds % 60 == 0 -> "${seconds / 60} min"
                    else -> "${seconds / 60} min ${seconds % 60} s"
                }
            },
            range = 0f..300f,
            stepSize = 5
        )
    },
        Setting(context, Defaults.KEY_MOVE_PINNED_KEYS, R.string.ime_settings) { setting ->
        SwitchPreference(
            name = "Mover teclas ancladas",
            key = setting.key,
            default = Defaults.PREF_MOVE_PINNED_KEYS,
            description = "Mantén presionado y arrastra un icono en la barra para intercambiar su posición"
        )
    },
        Setting(context, Defaults.KEY_FLOATING_EXIT_BUTTON, R.string.ime_settings) { setting ->
        SwitchPreference(
            name = "Botón salir de ventana flotante",
            key = setting.key,
            default = Defaults.PREF_FLOATING_EXIT_BUTTON,
            description = "Muestra un icono en la esquina inferior derecha del teclado flotante para volver al modo normal"
        )
    },
        Setting(context, Defaults.KEY_FLOATING_PERSISTENT_POS, R.string.ime_settings) { setting ->
        SwitchPreference(
            name = "Posición permanente del teclado flotante",
            key = setting.key,
            default = Defaults.PREF_FLOATING_PERSISTENT_POS,
            description = "Mantiene fija la ubicación donde colocaste el teclado flotante al abrirlo y cerrarlo hasta moverlo manualmente"
        )
    },
        Setting(context, Defaults.KEY_FLOATING_FIT_TOOLBAR_KEYS, R.string.ime_settings) { setting ->
        SwitchPreference(
            name = "Ajustar iconos de barra en modo flotante",
            key = setting.key,
            default = Defaults.PREF_FLOATING_FIT_TOOLBAR_KEYS,
            description = "Redimensiona automáticamente todos los iconos superiores (incluido el micrófono) para que quepan al reducir el teclado flotante"
        )
    },
        Setting(context, Defaults.KEY_REQUEST_MIC_ON_STARTUP, R.string.ime_settings) { setting ->
        SwitchPreference(
            name = "Solicitar permiso de micrófono al iniciar",
            key = setting.key,
            default = Defaults.PREF_REQUEST_MIC_ON_STARTUP,
            description = "Pide automáticamente el permiso de grabación de audio la primera vez que abres la aplicación si aún no está concedido"
        )
    },
    Setting(context, Defaults.KEY_DEDICATED_SUGGESTIONS_ROW, R.string.ime_settings) { setting ->
        SwitchPreference(
            name = "Fila superior dedicada para sugerencias",
            key = setting.key,
            default = Defaults.PREF_DEDICATED_SUGGESTIONS_ROW,
            description = "Muestra las palabras predictivas en una fila compacta encima de la barra de herramientas al escribir"
        )
    },
    Setting(context, Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_HEIGHT, R.string.ime_settings) { setting ->
        SliderPreference(
            name = "Altura de la fila de sugerencias",
            key = setting.key,
            default = Defaults.PREF_DEDICATED_SUGGESTIONS_ROW_HEIGHT,
            description = { dp -> "$dp dp" },
            range = 1f..60f,
            stepSize = 1
        )
    },
    Setting(context, Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_COUNT, R.string.ime_settings) { setting ->
        SliderPreference(
            name = "Número de palabras en la fila dedicada",
            key = setting.key,
            default = Defaults.PREF_DEDICATED_SUGGESTIONS_ROW_COUNT,
            description = { count -> if (count == 1) "1 palabra" else "$count palabras" },
            range = 1f..10f,
            stepSize = 1
        )
    },
    Setting(context, Defaults.KEY_BOTTOM_NAV_BAR_HEIGHT, R.string.ime_settings) { setting ->
        SliderPreference(
            name = "Altura de la barra inferior (teclado/ocultar)",
            key = setting.key,
            default = Defaults.PREF_BOTTOM_NAV_BAR_HEIGHT,
            description = { pct ->
                when {
                    pct <= 0 -> "Oculta (0% - sin barra inferior)"
                    pct >= 100 -> "Máximo (100% - altura original)"
                    else -> "$pct% de la altura original"
                }
            },
            range = 0f..100f,
            stepSize = 1
        )
    },
    Setting(context, Defaults.KEY_HIDE_PINNED_ON_SUGG, R.string.ime_settings) { setting -> SwitchPreference(name = "Ocultar teclas fijas al sugerir", key = setting.key, default = Defaults.PREF_HIDE_PINNED_ON_SUGG, description = "Oculta las teclas fijas al haber sugerencias y las restaura al elegir una (normal y flotante)") },
    Setting(context, Defaults.KEY_HIDE_PINNED_SUGG_COUNT, R.string.ime_settings) { setting -> SliderPreference(name = "Numero de sugerencias al ocultar teclas fijas", key = setting.key, default = Defaults.PREF_HIDE_PINNED_SUGG_COUNT, description = { c -> if (c == 1) "1 sugerencia" else "$c sugerencias" }, range = 1f..5f, stepSize = 1) }
)





