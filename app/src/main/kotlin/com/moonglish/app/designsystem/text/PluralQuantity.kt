package com.moonglish.app.designsystem.text

/**
 * A quantidade do plural para [count]: zero vai para a forma "outros" ("0 dias"), que é como o design
 * escreve ("Sequência de 0 dias"); o pt do CLDR põe o 0 na forma "um".
 */
internal fun pluralQuantity(count: Int): Int = if (count == 0) ZERO_AS_OTHER else count

/** Um número que cai na forma "outros" em pt e em en. */
private const val ZERO_AS_OTHER = 2
