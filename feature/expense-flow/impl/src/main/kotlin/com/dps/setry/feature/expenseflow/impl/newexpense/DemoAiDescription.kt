package com.dps.setry.feature.expenseflow.impl.newexpense

/**
 * TEMPORARY: prefills "Describe the expense" with the recording's demo sentence, so it doesn't have
 * to be typed on camera. Set to false (or delete this file and its call sites) to get the normal
 * empty field back. The prefilled text alone doesn't count as unsaved input.
 */
internal const val DEMO_AI_DESCRIPTION_ENABLED = true

internal const val DEMO_AI_DESCRIPTION =
    "Dinner for three. I had pasta for 20 euros and Maya had pizza for 15 euros. " +
        "Ben didn't eat anything, but he paid the whole bill. " +
        "We left a 10 euro tip shared by all three of us, split proportionally to what everyone ordered. " +
        "The total was 45 euros."

internal val initialAiDescription: String
    get() = if (DEMO_AI_DESCRIPTION_ENABLED) DEMO_AI_DESCRIPTION else ""

internal fun String.isDemoAiDescription(): Boolean = DEMO_AI_DESCRIPTION_ENABLED && this == DEMO_AI_DESCRIPTION
