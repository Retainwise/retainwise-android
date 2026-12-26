package com.retainwise.core

/**
 * The widget's built-in strings (UI and VUI in retainwise.js) in the same four languages. A survey's own `ui`
 * (translations._ui) wins over these. Two voice lines are reworded for phones: the web ones talk about the
 * browser's address bar ("vBlocked"), which an app doesn't have.
 */
object Strings {
    private val EN = mapOf(
        "next" to "Next", "submit" to "Submit", "close" to "Close survey", "of" to "of", "skip" to "Skip",
        "type" to "Type your answer", "by" to "Powered by", "sent" to "Your feedback is on its way.", "privacy" to "Privacy notice", "yes" to "Yes", "no" to "No", "name" to "Name",
        "email" to "Email", "phone" to "Phone", "stars" to "stars",
        "vRecord" to "Record a voice note", "vStop" to "Stop recording", "vPlay" to "Play voice note",
        "vPause" to "Pause voice note", "vDelete" to "Delete voice note", "vAgain" to "Record again",
        "vNote" to "Voice note", "vConsent" to "Your voice note goes to {org} with your answer and is written out as text.",
        "vConsentAny" to "Your voice note is sent with your answer and written out as text.",
        "vWait" to "Allow the microphone to start recording.",
        "vRec" to "Recording. Select Stop recording when you are done.",
        "vDone" to "Voice note recorded, {time} long. You can play it, record again or send it.",
        "vMax" to "Recording stopped at the 2 minute limit.", "vLeft" to "{time} left",
        "vAsk" to "No microphone yet. Tap Record a voice note to allow it, or type instead.",
        "vBlocked" to "Microphone access is off for this app. Turn it on in your phone's Settings, then tap Record a voice note again. Or type instead.",
        "vShort" to "That was too short. Try again.", "vGone" to "Voice note deleted.",
        "vNone" to "Microphone not available — type instead.", "vFinish" to "Stop the recording first.",
    )

    private val FR = mapOf(
        "next" to "Suivant", "submit" to "Envoyer", "close" to "Fermer", "of" to "sur", "skip" to "Passer",
        "type" to "Votre réponse", "by" to "Propulsé par", "sent" to "Votre avis est en route.", "privacy" to "Avis de confidentialité", "yes" to "Oui", "no" to "Non", "name" to "Nom",
        "email" to "E-mail", "phone" to "Téléphone", "stars" to "étoiles",
        "vRecord" to "Enregistrer un message vocal", "vStop" to "Arrêter l'enregistrement",
        "vPlay" to "Écouter le message vocal", "vPause" to "Mettre en pause", "vDelete" to "Supprimer le message vocal",
        "vAgain" to "Recommencer", "vNote" to "Message vocal",
        "vConsent" to "Votre message vocal est envoyé à {org} avec votre réponse, puis transcrit en texte.",
        "vConsentAny" to "Votre message vocal est envoyé avec votre réponse, puis transcrit en texte.",
        "vWait" to "Autorisez le micro pour commencer l'enregistrement.",
        "vRec" to "Enregistrement en cours. Choisissez Arrêter l'enregistrement quand vous avez fini.",
        "vDone" to "Message vocal enregistré, durée {time}. Vous pouvez l’écouter, recommencer ou l’envoyer.",
        "vMax" to "Enregistrement arrêté à la limite de 2 minutes.", "vLeft" to "encore {time}",
        "vAsk" to "Pas encore de micro. Touchez Enregistrer un message vocal pour l’autoriser, ou écrivez votre réponse.",
        "vBlocked" to "L’accès au micro est désactivé pour cette application. Activez-le dans les Réglages de votre téléphone, puis touchez à nouveau Enregistrer un message vocal. Ou écrivez votre réponse.",
        "vShort" to "C’était trop court. Réessayez.", "vGone" to "Message vocal supprimé.",
        "vNone" to "Micro indisponible : écrivez plutôt votre réponse.", "vFinish" to "Arrêtez d'abord l'enregistrement.",
    )

    private val DE = mapOf(
        "next" to "Weiter", "submit" to "Senden", "close" to "Schließen", "of" to "von", "skip" to "Überspringen",
        "type" to "Ihre Antwort", "by" to "Bereitgestellt von", "sent" to "Ihr Feedback ist unterwegs.", "privacy" to "Datenschutzhinweis", "yes" to "Ja", "no" to "Nein", "name" to "Name",
        "email" to "E-Mail", "phone" to "Telefon", "stars" to "Sterne",
        "vRecord" to "Sprachnachricht aufnehmen", "vStop" to "Aufnahme beenden", "vPlay" to "Sprachnachricht abspielen",
        "vPause" to "Pause", "vDelete" to "Sprachnachricht löschen", "vAgain" to "Neu aufnehmen",
        "vNote" to "Sprachnachricht", "vConsent" to "Ihre Sprachnachricht geht mit Ihrer Antwort an {org} und wird als Text abgeschrieben.",
        "vConsentAny" to "Ihre Sprachnachricht wird mit Ihrer Antwort gesendet und als Text abgeschrieben.",
        "vWait" to "Erlauben Sie das Mikrofon, um die Aufnahme zu starten.",
        "vRec" to "Aufnahme läuft. Wählen Sie Aufnahme beenden, wenn Sie fertig sind.",
        "vDone" to "Sprachnachricht aufgenommen, {time} lang. Sie können sie anhören, neu aufnehmen oder senden.",
        "vMax" to "Aufnahme nach 2 Minuten beendet.", "vLeft" to "noch {time}",
        "vAsk" to "Noch kein Mikrofon. Tippen Sie auf Sprachnachricht aufnehmen, um es zu erlauben, oder schreiben Sie Ihre Antwort.",
        "vBlocked" to "Der Mikrofonzugriff ist für diese App ausgeschaltet. Schalten Sie ihn in den Einstellungen Ihres Telefons ein und tippen Sie dann erneut auf Sprachnachricht aufnehmen. Oder schreiben Sie Ihre Antwort.",
        "vShort" to "Das war zu kurz. Bitte noch einmal.", "vGone" to "Sprachnachricht gelöscht.",
        "vNone" to "Mikrofon nicht verfügbar – bitte schreiben Sie Ihre Antwort.", "vFinish" to "Beenden Sie zuerst die Aufnahme.",
    )

    private val ES = mapOf(
        "next" to "Siguiente", "submit" to "Enviar", "close" to "Cerrar", "of" to "de", "skip" to "Omitir",
        "type" to "Tu respuesta", "by" to "Con la tecnología de", "sent" to "Tu opinión está en camino.", "privacy" to "Aviso de privacidad", "yes" to "Sí", "no" to "No", "name" to "Nombre",
        "email" to "Correo", "phone" to "Teléfono", "stars" to "estrellas",
        "vRecord" to "Grabar una nota de voz", "vStop" to "Detener la grabación", "vPlay" to "Escuchar la nota de voz",
        "vPause" to "Pausar", "vDelete" to "Eliminar la nota de voz", "vAgain" to "Grabar de nuevo",
        "vNote" to "Nota de voz", "vConsent" to "Tu nota de voz se envía a {org} con tu respuesta y se transcribe a texto.",
        "vConsentAny" to "Tu nota de voz se envía con tu respuesta y se transcribe a texto.",
        "vWait" to "Permite el micrófono para empezar a grabar.",
        "vRec" to "Grabando. Elige Detener la grabación cuando termines.",
        "vDone" to "Nota de voz grabada, dura {time}. Puedes escucharla, grabar de nuevo o enviarla.",
        "vMax" to "Grabación detenida al llegar a 2 minutos.", "vLeft" to "quedan {time}",
        "vAsk" to "Aún sin micrófono. Toca Grabar una nota de voz para permitirlo, o escribe tu respuesta.",
        "vBlocked" to "El acceso al micrófono está desactivado para esta app. Actívalo en los Ajustes del teléfono y toca de nuevo Grabar una nota de voz. O escribe tu respuesta.",
        "vShort" to "Fue demasiado corta. Inténtalo de nuevo.", "vGone" to "Nota de voz eliminada.",
        "vNone" to "Micrófono no disponible: escribe tu respuesta.", "vFinish" to "Detén la grabación primero.",
    )

    private val ALL = mapOf("en" to EN, "fr" to FR, "de" to DE, "es" to ES)

    val keys: Set<String> get() = EN.keys

    /** Every string for a survey: its own `ui` first, then its language (first two letters), then English. */
    fun resolve(locale: String?, overrides: Map<String, String> = emptyMap()): Map<String, String> {
        val lang = (locale ?: "en").take(2).lowercase()
        val src = ALL[lang] ?: EN
        val out = LinkedHashMap<String, String>()
        for ((k, en) in EN) {
            val o = overrides[k]
            // The line under a thank-you: nothing in a language we don't have, rather than English under it.
            out[k] = if (!o.isNullOrEmpty()) o else if (k == "sent" && lang !in ALL) "" else src[k] ?: en
        }
        return out
    }

    /** "{time} left" with {time} filled in. Unknown placeholders stay as they are. */
    fun fill(template: String, values: Map<String, String>): String =
        Regex("\\{(\\w+)\\}").replace(template) { m -> values[m.groupValues[1]] ?: m.value }
}
