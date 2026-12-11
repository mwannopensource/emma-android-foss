package com.wannlabs.emma.core

/**
 * Production endpoints and constants for the Emma Android Assistant.
 * Uses the shared Wannlabs platform backend (Supabase Auth + Builder API + Voice Pool).
 */
object EmmaConfig {
    const val SUPABASE_URL = "https://sb.getopensign.com"
    const val SUPABASE_ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJyb2xlIjoiYW5vbiIsImlzcyI6InN1cGFiYXNlIiwiaWF0IjoxNzkwMDkxMDI1LCJleHAiOjE5NDc3NzEwMjV9.SR2fxLiSSD4sOvsGpK3IUdCICDa-IDLz2ILBQThorls"

    const val API_BASE_URL = "https://build.wannlabs.com/api"
    const val CHAT_WS_URL = "wss://build.wannlabs.com/api/wlchat/ws"
    const val VOICE_WS_URL = "wss://build.wannlabs.com/api/voice/ws"
    const val CALENDAR_BASE_URL = "https://build.wannlabs.com/api/calendar/v1"
    const val WANNLABS_MAIL_PACKAGE = "com.wannlabs.mail"
    const val WANNLABS_CALENDAR_PACKAGE = "com.wannlabs.calendar"
    const val WANNAMIA_STORE_PACKAGE = "com.wannlabs.wannamia.store"
    const val WANNAMIA_STORE_URL = "https://store.wannlabs.com"

    const val NOTIFICATION_CHANNEL_AGENT = "emma_agent_status"
    const val NOTIFICATION_CHANNEL_RESULTS = "emma_task_results"
    const val NOTIFICATION_CHANNEL_CALLS = "emma_incoming_calls"
    const val NOTIFICATION_CHANNEL_MESSAGES = "emma_sms_mms_messages"
    const val DEEP_LINK_SCHEME = "emma"
    const val OAUTH_CALLBACK_WEB_URL = "https://wannlabs.com/downloads/emma-auth-callback.html"
}
