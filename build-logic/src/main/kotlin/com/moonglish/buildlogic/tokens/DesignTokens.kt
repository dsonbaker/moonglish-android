package com.moonglish.buildlogic.tokens

import groovy.json.JsonSlurper
import java.io.File
import kotlin.math.roundToInt

/**
 * Leitura dos tokens de design do hub (formato DTCG 2025.10) para o gerador de tema Android.
 *
 * Compõe `core.tokens.json` com cada arquivo de tema (`semantic.light` e `semantic.dark`), como
 * descreve `moonglish.resolver.json`, sem depender de uma ferramenta que leia o resolver.
 * Decisão de design: `docs/design/decisions/2026-11-28-tokens-base.md` (hub).
 */
data class DesignTokenSet(
    /** Papéis de cor do tema claro, por nome do papel (por exemplo `surface`). */
    val light: Map<String, ArgbColor>,
    /** Papéis de cor do tema escuro, com as mesmas chaves do claro. */
    val dark: Map<String, ArgbColor>,
    /** Cores do núcleo (sem tema), pelo caminho completo (por exemplo `color.brand.indigo`). */
    val coreColors: Map<String, ArgbColor>,
    /** Espaçamentos em dp, por nome (`xs`, `sm`...). */
    val spacing: Map<String, Double>,
    /** Raios em dp, por nome. Raios com equivalente Android em `$extensions` ficam em [radiusShapes]. */
    val radius: Map<String, Double>,
    /** Raios trocados por uma forma pronta do Compose (por exemplo `full` para `CircleShape`). */
    val radiusShapes: Map<String, String>,
    /** Tamanhos em dp, por nome (`touch-min`). */
    val size: Map<String, Double>,
    /** Durações de movimento em milissegundos, por nome (`short`, `medium`). */
    val durationsMillis: Map<String, Long>,
    /** Papel de tipografia para o estilo da escala M3 (por exemplo `screen-title` para `headlineMedium`). */
    val typography: Map<String, String>,
)

/** Cor em ARGB de 32 bits (0xAARRGGBB). */
data class ArgbColor(val argb: Long) {
    val hex: String get() = "%08X".format(argb)
}

class DesignTokenException(message: String) : RuntimeException(message)

object DesignTokensReader {
    const val CORE_FILE = "core.tokens.json"
    const val LIGHT_FILE = "semantic.light.tokens.json"
    const val DARK_FILE = "semantic.dark.tokens.json"

    private const val EXTENSION_KEY = "app.moonglish"

    fun read(tokensDir: File): DesignTokenSet {
        fun load(name: String): Map<String, Any?> {
            val file = File(tokensDir, name)
            if (!file.isFile) {
                throw DesignTokenException(
                    "Arquivo de tokens não encontrado: ${file.path}. " +
                        "Ajuste a propriedade moonglish.designTokensDir.",
                )
            }
            @Suppress("UNCHECKED_CAST")
            return JsonSlurper().parse(file, "UTF-8") as Map<String, Any?>
        }
        return parse(load(CORE_FILE), load(LIGHT_FILE), load(DARK_FILE))
    }

    fun parse(
        core: Map<String, Any?>,
        light: Map<String, Any?>,
        dark: Map<String, Any?>,
    ): DesignTokenSet {
        val coreTokens = flatten(core)
        val lightTokens = coreTokens + flatten(light)
        val darkTokens = coreTokens + flatten(dark)

        val lightRoles = themeRoles(flatten(light), lightTokens)
        val darkRoles = themeRoles(flatten(dark), darkTokens)
        if (lightRoles.keys != darkRoles.keys) {
            val onlyLight = lightRoles.keys - darkRoles.keys
            val onlyDark = darkRoles.keys - lightRoles.keys
            throw DesignTokenException(
                "Os temas claro e escuro precisam ter as mesmas chaves. " +
                    "Só no claro: $onlyLight. Só no escuro: $onlyDark.",
            )
        }

        val coreColors =
            coreTokens
                .filterValues { it.type == "color" }
                .filterKeys { it.startsWith("color.brand.") || it.startsWith("color.palette.") }
                .mapValues { (path, _) -> color(path, coreTokens) }

        return DesignTokenSet(
            light = lightRoles,
            dark = darkRoles,
            coreColors = coreColors,
            spacing = dimensionGroup("space", coreTokens),
            radius =
                dimensionGroup("radius", coreTokens)
                    .filterKeys { androidShape(coreTokens.getValue("radius.$it")) == null },
            radiusShapes =
                coreTokens
                    .filterKeys { it.startsWith("radius.") }
                    .mapNotNull { (path, token) -> androidShape(token)?.let { path.removePrefix("radius.") to it } }
                    .toMap(),
            size = dimensionGroup("size", coreTokens),
            durationsMillis =
                coreTokens
                    .filterKeys { it.startsWith("motion.duration.") }
                    .mapKeys { it.key.removePrefix("motion.duration.") }
                    .mapValues { (name, _) -> duration("motion.duration.$name", coreTokens) },
            typography =
                coreTokens
                    .filterKeys { it.startsWith("typography.") }
                    .mapKeys { it.key.removePrefix("typography.") }
                    .mapValues { (name, token) ->
                        val android = extension(token)?.get("android") as? Map<*, *>
                        android?.get("m3") as? String
                            ?: throw DesignTokenException(
                                "typography.$name não tem \$extensions.$EXTENSION_KEY.android.m3",
                            )
                    },
        )
    }

    /** Token já achatado: caminho com pontos, tipo herdado do grupo, valor bruto e extensões. */
    data class Token(val type: String?, val value: Any?, val extensions: Map<*, *>?)

    private fun flatten(
        node: Map<String, Any?>,
        prefix: String = "",
        inheritedType: String? = null,
        out: MutableMap<String, Token> = linkedMapOf(),
    ): Map<String, Token> {
        val groupType = node["\$type"] as? String ?: inheritedType
        for ((key, child) in node) {
            if (key.startsWith("$") || child !is Map<*, *>) continue
            @Suppress("UNCHECKED_CAST")
            val childMap = child as Map<String, Any?>
            val path = if (prefix.isEmpty()) key else "$prefix.$key"
            if (childMap.containsKey("\$value")) {
                out[path] =
                    Token(
                        type = childMap["\$type"] as? String ?: groupType,
                        value = childMap["\$value"],
                        extensions = childMap["\$extensions"] as? Map<*, *>,
                    )
            } else {
                flatten(childMap, path, groupType, out)
            }
        }
        return out
    }

    private fun themeRoles(
        themeTokens: Map<String, Token>,
        all: Map<String, Token>,
    ): Map<String, ArgbColor> =
        themeTokens
            .filterKeys { it.startsWith("color.") }
            .mapKeys { it.key.removePrefix("color.") }
            .mapValues { (role, _) -> color("color.$role", all) }

    private fun resolve(
        path: String,
        all: Map<String, Token>,
        seen: Set<String> = emptySet(),
    ): Token {
        if (path in seen) throw DesignTokenException("Alias circular em $path")
        val token = all[path] ?: throw DesignTokenException("Token não encontrado: $path")
        val value = token.value
        if (value is String && value.startsWith("{") && value.endsWith("}")) {
            val target = resolve(value.substring(1, value.length - 1), all, seen + path)
            return target.copy(type = token.type ?: target.type)
        }
        return token
    }

    private fun color(
        path: String,
        all: Map<String, Token>,
    ): ArgbColor {
        val value =
            resolve(path, all).value as? Map<*, *>
                ?: throw DesignTokenException("$path não é uma cor DTCG")
        val hex =
            (value["hex"] as? String)?.removePrefix("#")
                ?: throw DesignTokenException("$path não tem o campo hex")
        if (hex.length != 6) throw DesignTokenException("$path: hex inválido #$hex")
        val alpha = (value["alpha"] as? Number)?.toDouble() ?: 1.0
        val a = (alpha.coerceIn(0.0, 1.0) * 255).roundToInt().toLong()
        return ArgbColor((a shl 24) or hex.toLong(16))
    }

    private fun dimensionGroup(
        group: String,
        all: Map<String, Token>,
    ): Map<String, Double> =
        all
            .filterKeys { it.startsWith("$group.") }
            .mapKeys { it.key.removePrefix("$group.") }
            .mapValues { (name, _) -> dimension("$group.$name", all) }

    private fun dimension(
        path: String,
        all: Map<String, Token>,
    ): Double {
        val value =
            resolve(path, all).value as? Map<*, *>
                ?: throw DesignTokenException("$path não é uma dimensão DTCG")
        val unit = value["unit"]
        if (unit != "px") throw DesignTokenException("$path: unidade $unit não suportada (use px, 1 px = 1 dp)")
        return (value["value"] as Number).toDouble()
    }

    private fun duration(
        path: String,
        all: Map<String, Token>,
    ): Long {
        val value =
            resolve(path, all).value as? Map<*, *>
                ?: throw DesignTokenException("$path não é uma duração DTCG")
        val amount = (value["value"] as Number).toDouble()
        return when (value["unit"]) {
            "ms" -> amount.roundToInt().toLong()
            "s" -> (amount * 1000).roundToInt().toLong()
            else -> throw DesignTokenException("$path: unidade ${value["unit"]} não suportada")
        }
    }

    private fun extension(token: Token): Map<*, *>? = token.extensions?.get(EXTENSION_KEY) as? Map<*, *>

    private fun androidShape(token: Token): String? = extension(token)?.get("android") as? String
}
