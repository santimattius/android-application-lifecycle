package io.github.santimattius.app.lifecycle.core

/**
 * Privacy safe copy of the relevant parts of an intent. It intentionally carries neither extra
 * values nor the full data URI, and holds no reference to the original intent.
 *
 * @property action intent action.
 * @property componentClassName class name of the explicit target, `null` for implicit intents.
 * @property dataScheme scheme of the data URI.
 * @property categories intent categories.
 * @property flags intent flags.
 * @property extraKeys names of the extras, without their values.
 */
data class IntentSnapshot(
    val action: String?,
    val componentClassName: String?,
    val dataScheme: String?,
    val categories: Set<String>,
    val flags: Int,
    val extraKeys: Set<String>,
)
