package com.zenith.studio.domain.three3d.procedural

/**
 * Deterministic pre-execution static security & stability guardrail validator
 * for pasted or imported procedural Three.js model scripts (`Zenith3DModuleSpec v1`).
 *
 * Strictly executes BEFORE any code reaches the sandboxed WebView runtime so
 * network escapes, DOM/storage probes, external URLs, renderer allocations, and
 * unbounded timer loops are rejected inline with exact 1-based line numbers.
 */
object Procedural3DCodeValidator {

    const val MAX_TRIANGLES = 120_000
    const val MAX_TEXTURES = 24
    const val MAX_TEXTURE_DIM = 2048
    const val MAX_CODE_BYTES = 512 * 1024

    sealed class CodeValidationResult {
        data object Valid : CodeValidationResult()
        data class Invalid(
            val error: ProceduralModelLoadState.SyntaxOrGuardrailError
        ) : CodeValidationResult()
    }

    private data class ForbiddenRule(
        val regex: Regex,
        val title: String,
        val reason: String
    )

    private val FORBIDDEN_RULES: List<ForbiddenRule> = listOf(
        ForbiddenRule(
            regex = Regex("""\bfetch\s*\("""),
            title = "Network Access Blocked (fetch)",
            reason = "Zenith 3D models must run 100% offline. Remove fetch(...) and generate textures procedurally via helpers.makeNoiseTexture() or helpers.createCanvasTexture()."
        ),
        ForbiddenRule(
            regex = Regex("""\bXMLHttpRequest\b"""),
            title = "Network Access Blocked (XMLHttpRequest)",
            reason = "XMLHttpRequest is disabled in the offline 3D sandbox. Use procedural geometry and CanvasTexture helpers instead."
        ),
        ForbiddenRule(
            regex = Regex("""\bWebSocket\b"""),
            title = "Network Access Blocked (WebSocket)",
            reason = "WebSocket connections are blocked in the offline 3D sandbox."
        ),
        ForbiddenRule(
            regex = Regex("""\bimport\s*\("""),
            title = "Dynamic Import Blocked",
            reason = "Dynamic import() is prohibited. Use the injected THREE and helpers arguments directly."
        ),
        ForbiddenRule(
            regex = Regex("""https?://""", RegexOption.IGNORE_CASE),
            title = "External URL Blocked",
            reason = "External http:// or https:// URLs are blocked so models work 100% offline without broken textures. Use helpers.createCanvasTexture() or helpers.makeNoiseTexture()."
        ),
        ForbiddenRule(
            regex = Regex("""\bdocument\s*\.\s*cookie\b"""),
            title = "DOM Escape Blocked (document.cookie)",
            reason = "Accessing document.cookie is strictly prohibited inside model scripts."
        ),
        ForbiddenRule(
            regex = Regex("""\bwindow\s*\.\s*open\b"""),
            title = "Window Escape Blocked (window.open)",
            reason = "Calling window.open is strictly prohibited inside model scripts."
        ),
        ForbiddenRule(
            regex = Regex("""\blocalStorage\b"""),
            title = "Storage Access Blocked (localStorage)",
            reason = "localStorage access is blocked in the 3D model sandbox."
        ),
        ForbiddenRule(
            regex = Regex("""\bsessionStorage\b"""),
            title = "Storage Access Blocked (sessionStorage)",
            reason = "sessionStorage access is blocked in the 3D model sandbox."
        ),
        ForbiddenRule(
            regex = Regex("""\bindexedDB\b"""),
            title = "Storage Access Blocked (indexedDB)",
            reason = "indexedDB access is blocked in the 3D model sandbox."
        ),
        ForbiddenRule(
            regex = Regex("""\beval\s*\("""),
            title = "Dynamic Code Execution Blocked (eval)",
            reason = "eval() is forbidden for security and stability."
        ),
        ForbiddenRule(
            regex = Regex("""\bnew\s+Function\s*\("""),
            title = "Dynamic Code Execution Blocked (Function)",
            reason = "new Function() is forbidden inside procedural model scripts."
        ),
        ForbiddenRule(
            regex = Regex("""\bnew\s+THREE\s*\.\s*WebGLRenderer\b|\bWebGLRenderer\b"""),
            title = "Renderer Allocation Blocked",
            reason = "Do NOT create a WebGLRenderer, Scene, or Camera. Zenith Studio manages the shared WebGLRenderer automatically — return { group, mockupSlots, customControls, lights } from createZenithModel(THREE, helpers)."
        ),
        ForbiddenRule(
            regex = Regex("""\brequestAnimationFrame\s*\("""),
            title = "Animation Loop Blocked (requestAnimationFrame)",
            reason = "Do NOT start a requestAnimationFrame loop. Zenith Studio drives rendering on demand."
        ),
        ForbiddenRule(
            regex = Regex("""\bsetInterval\s*\("""),
            title = "Timer Loop Blocked (setInterval)",
            reason = "setInterval() is forbidden inside procedural model scripts."
        ),
        ForbiddenRule(
            regex = Regex("""\bsetTimeout\s*\("""),
            title = "Timer Call Blocked (setTimeout)",
            reason = "setTimeout() is forbidden inside procedural model scripts."
        ),
        ForbiddenRule(
            regex = Regex("""\bTextureLoader\b|\bGLTFLoader\b|\bRGBELoader\b"""),
            title = "External Loader Blocked",
            reason = "External file/URL loaders are disabled offline. Build procedural textures with helpers.createCanvasTexture() and helpers.makeNoiseTexture()."
        )
    )

    fun validateZenith3DCode(source: String): CodeValidationResult {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) {
            return CodeValidationResult.Invalid(
                ProceduralModelLoadState.SyntaxOrGuardrailError(
                    title = "No Model Code Provided",
                    detail = "Paste a createZenithModel(THREE, helpers) script or load a .js / .z3d.js file.",
                    line = 1
                )
            )
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_CODE_BYTES) {
            return CodeValidationResult.Invalid(
                ProceduralModelLoadState.SyntaxOrGuardrailError(
                    title = "Script Exceeds 512 KB Limit",
                    detail = "Procedural Three.js scripts must stay under 512 KB to keep mobile parsing fast and memory-safe.",
                    line = 1
                )
            )
        }

        val lines = source.lines()
        for (idx in lines.indices) {
            val lineText = lines[idx]
            val lineNo = idx + 1
            for (rule in FORBIDDEN_RULES) {
                if (rule.regex.containsMatchIn(lineText)) {
                    return CodeValidationResult.Invalid(
                        ProceduralModelLoadState.SyntaxOrGuardrailError(
                            title = rule.title,
                            detail = rule.reason,
                            line = lineNo
                        )
                    )
                }
            }
        }

        // Check for static ESM import/export statements that would throw SyntaxError in function sandbox
        for (idx in lines.indices) {
            val l = lines[idx].trimStart()
            if (l.startsWith("import ") || l.startsWith("export ")) {
                return CodeValidationResult.Invalid(
                    ProceduralModelLoadState.SyntaxOrGuardrailError(
                        title = "Module Import/Export Syntax Not Allowed",
                        detail = "Remove top-level import/export statements. Define a plain `function createZenithModel(THREE, helpers) { ... }` using the injected THREE and helpers arguments.",
                        line = idx + 1
                    )
                )
            }
        }

        // Ensure createZenithModel entry point is declared
        val hasEntryPoint = Regex("""function\s+createZenithModel\s*\(|(?:const|let|var)\s+createZenithModel\s*=""").containsMatchIn(source)
        if (!hasEntryPoint) {
            return CodeValidationResult.Invalid(
                ProceduralModelLoadState.SyntaxOrGuardrailError(
                    title = "Missing createZenithModel(THREE, helpers)",
                    detail = "The script must define `function createZenithModel(THREE, helpers)` and return `{ meta, group, mockupSlots, customControls, lights }`.",
                    line = 1
                )
            )
        }

        // Verify balanced delimiters (braces/parens/brackets) outside string literals and comments
        val balanceErr = checkDelimiterBalance(source)
        if (balanceErr != null) {
            return CodeValidationResult.Invalid(balanceErr)
        }

        return CodeValidationResult.Valid
    }

    private fun checkDelimiterBalance(source: String): ProceduralModelLoadState.SyntaxOrGuardrailError? {
        val stack = ArrayDeque<Pair<Char, Int>>()
        var line = 1
        var i = 0
        val n = source.length
        var inSingle = false
        var inDouble = false
        var inTemplate = false
        var inLineComment = false
        var inBlockComment = false

        while (i < n) {
            val ch = source[i]
            val next = if (i + 1 < n) source[i + 1] else '\u0000'
            if (ch == '\n') {
                line++
                inLineComment = false
                i++
                continue
            }
            if (inLineComment) {
                i++
                continue
            }
            if (inBlockComment) {
                if (ch == '*' && next == '/') {
                    inBlockComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (inSingle) {
                if (ch == '\\') { i += 2; continue }
                if (ch == '\'') inSingle = false
                i++
                continue
            }
            if (inDouble) {
                if (ch == '\\') { i += 2; continue }
                if (ch == '"') inDouble = false
                i++
                continue
            }
            if (inTemplate) {
                if (ch == '\\') { i += 2; continue }
                if (ch == '`') inTemplate = false
                i++
                continue
            }

            if (ch == '/' && next == '/') {
                inLineComment = true
                i += 2
                continue
            }
            if (ch == '/' && next == '*') {
                inBlockComment = true
                i += 2
                continue
            }
            when (ch) {
                '\'' -> inSingle = true
                '"' -> inDouble = true
                '`' -> inTemplate = true
                '{', '(', '[' -> stack.addLast(ch to line)
                '}', ')', ']' -> {
                    val expected = when (ch) {
                        '}' -> '{'
                        ')' -> '('
                        else -> '['
                    }
                    if (stack.isEmpty() || stack.last().first != expected) {
                        return ProceduralModelLoadState.SyntaxOrGuardrailError(
                            title = "Unmatched Closing '$ch'",
                            detail = "Syntax error: unexpected '$ch' with no matching opening '$expected'.",
                            line = line
                        )
                    }
                    stack.removeLast()
                }
            }
            i++
        }

        if (inSingle || inDouble || inTemplate) {
            return ProceduralModelLoadState.SyntaxOrGuardrailError(
                title = "Unterminated String Literal",
                detail = "A string or template literal was opened but never closed.",
                line = line
            )
        }
        if (stack.isNotEmpty()) {
            val (openCh, openLine) = stack.last()
            return ProceduralModelLoadState.SyntaxOrGuardrailError(
                title = "Unclosed '$openCh'",
                detail = "Opening '$openCh' on line $openLine was never closed.",
                line = openLine
            )
        }
        return null
    }

    /**
     * Generates a ready-to-paste AI repair prompt when code validation or runtime execution fails.
     */
    fun formatCopyFixPrompt(
        error: ProceduralModelLoadState.SyntaxOrGuardrailError,
        sourceCode: String
    ): String {
        val lineInfo = error.line?.let { " at line $it" } ?: ""
        return buildString {
            appendLine("Fix this Zenith Studio procedural Three.js script so it strictly follows Zenith3DModuleSpec v1.")
            appendLine()
            appendLine("ERROR$lineInfo: ${error.title}")
            appendLine("DETAILS: ${error.detail}")
            appendLine()
            appendLine("REQUIREMENTS:")
            appendLine("- Return ONLY one JavaScript code block defining `function createZenithModel(THREE, helpers)`.")
            appendLine("- ZERO imports, ZERO fetch/http URLs, ZERO WebGLRenderer/Scene/Camera/requestAnimationFrame/setTimeout/setInterval.")
            appendLine("- Keep total triangles under 120,000 and textures under 24 (<= 2048px).")
            appendLine("- Use helpers.makeNoiseTexture(), helpers.createCanvasTexture(), helpers.makeRoundedBoxGeometry(), and helpers.createMockupMaterial().")
            appendLine()
            appendLine("BROKEN SCRIPT:")
            appendLine("```js")
            appendLine(sourceCode.take(12_000))
            appendLine("```")
        }
    }
}
