package ime.imeui

/** Privacy gates shared by toolbar rendering and the keyboard's learning pipeline. */
internal object IncognitoModePolicy {
    fun canShowSuggestions(incognitoModeEnabled: Boolean): Boolean = !incognitoModeEnabled

    fun canRememberTypedWords(incognitoModeEnabled: Boolean): Boolean = !incognitoModeEnabled
}
