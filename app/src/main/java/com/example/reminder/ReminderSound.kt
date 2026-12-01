package com.example.reminder

/**
 * Abstraction for reminder sounds.
 * Stage A/B uses the system default notification sound with a clean sound abstraction.
 * Stage C will introduce selectable audio assets and custom previews.
 */
enum class ReminderSoundType {
    DEFAULT,
    SYSTEM_DEFAULT,
    CUSTOM_FUTURE
}
