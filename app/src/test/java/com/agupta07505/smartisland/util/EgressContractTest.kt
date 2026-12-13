/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract test for outbound network discipline:
 * 1. Only [NetworkGate] may invoke `openConnection(`.
 * 2. Every URL host literal in `src/main/java` must appear in both
 *    `src/test/resources/egress_hosts.txt` and `PRIVACY.md`.
 */
class EgressContractTest {

    private val mainJavaRoot = File("src/main/java/com/agupta07505/smartisland")
    private val allowedHostsFile = File("src/test/resources/egress_hosts.txt")
    private val privacyPolicyFile = File("../PRIVACY.md").takeIf { it.exists() } ?: File("PRIVACY.md")

    private val urlHostPattern = Regex("""https?://([A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+)""")
    private val rawOpenConnectionCallPattern = Regex("""(?<!NetworkGate)\.openConnection\s*\(""")
    private val rawUrlImportOrCtorPattern = Regex("""(?:import\s+java\.net\.URL\b|\bjava\.net\.Socket\b|\bSocket\s*\()""")
    private val blockCommentPattern = Regex("""/\*.*?\*/""", setOf(RegexOption.DOT_MATCHES_ALL))

    private fun stripCommentsOutsideStrings(source: String): String {
        val withoutBlocks = blockCommentPattern.replace(source) { "" }
        return withoutBlocks.lines()
            .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            .joinToString("\n")
    }

    @Test
    fun onlyNetworkGateMayOpenHttpConnections() {
        val violators = mutableListOf<String>()
        mainJavaRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(mainJavaRoot).path.replace('\\', '/')
                if (rel == "util/NetworkGate.kt") return@forEach
                val code = stripCommentsOutsideStrings(file.readText())
                if (rawOpenConnectionCallPattern.containsMatchIn(code) || rawUrlImportOrCtorPattern.containsMatchIn(code)) {
                    violators += rel
                }
            }
        assertEquals(
            "Only util/NetworkGate.kt may open HTTP/URL connections; bypasses found in $violators",
            emptyList<String>(),
            violators
        )
    }

    @Test
    fun allUrlHostsInMainSourceAreDocumentedInAllowlistAndPrivacyPolicy() {
        assertTrue("egress_hosts.txt missing", allowedHostsFile.exists())
        assertTrue("PRIVACY.md missing", privacyPolicyFile.exists())

        val allowlisted = allowedHostsFile.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toSet()

        val privacyText = privacyPolicyFile.readText()
        val foundHosts = sortedSetOf<String>()
        mainJavaRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val code = stripCommentsOutsideStrings(file.readText())
                urlHostPattern.findAll(code).forEach { match ->
                    foundHosts += match.groupValues[1].lowercase()
                }
            }

        val missingFromAllowlist = foundHosts - allowlisted
        assertEquals(
            "Undocumented URL host(s) in src/main/java missing from egress_hosts.txt: $missingFromAllowlist",
            emptySet<String>(),
            missingFromAllowlist
        )

        val missingFromPrivacy = foundHosts.filterNot { host -> privacyText.contains(host, ignoreCase = true) }
        assertEquals(
            "URL host(s) in src/main/java missing from PRIVACY.md disclosure: $missingFromPrivacy",
            emptyList<String>(),
            missingFromPrivacy
        )
    }
}
