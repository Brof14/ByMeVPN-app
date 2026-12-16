package com.example.bymevpn.data.subscription

import com.example.bymevpn.data.api.ServerNode
import org.junit.Assert.assertEquals
import org.junit.Test

class ManualServerChoicesPolicyTest {
    @Test
    fun pickerShowsOnePrimaryNonXhttpNodeForGermanyPolandSpainAndSwedenInOrder() {
        val servers = listOf(
            ServerNode(nodeCode = "es-xhttp", country = "Spain", countryCode = "ES", protocol = "VLESS Reality", network = "xhttp"),
            ServerNode(nodeCode = "de-xhttp", country = "Germany", countryCode = "DE", protocol = "VLESS Reality", network = "xhttp"),
            ServerNode(nodeCode = "de-tcp-backup", country = "Germany", countryCode = "DE", protocol = "VLESS Reality", network = "tcp", pingMs = 80),
            ServerNode(nodeCode = "de-tcp-main", country = "Germany", countryCode = "DE", protocol = "VLESS Reality", network = "tcp", pingMs = 35),
            ServerNode(nodeCode = "pl-tcp", country = "Poland", countryCode = "PL", protocol = "VLESS Reality", network = "tcp", pingMs = 55),
            ServerNode(nodeCode = "es-tcp", country = "Spain", countryCode = "ES", protocol = "VLESS Reality", network = "tcp", pingMs = 65),
            ServerNode(nodeCode = "se-tcp", country = "Sweden", countryCode = "SE", protocol = "VLESS Reality", network = "tcp", pingMs = 48),
            ServerNode(nodeCode = "fr-tcp", country = "France", countryCode = "FR", protocol = "VLESS Reality", network = "tcp")
        )

        val selected = ManualServerChoicesPolicy.select(
            servers = servers,
            isRussian = true,
            isXhttp = { it.network == "xhttp" || it.network == "splithttp" }
        )

        assertEquals(listOf("de-tcp-main", "pl-tcp", "es-tcp", "se-tcp"), selected.map { it.nodeCode })
        assertEquals(listOf("DE", "PL", "ES", "SE"), selected.map { it.countryCode })
        assertEquals(listOf("Германия", "Польша", "Испания", "Швеция"), selected.map { it.displayName })
    }

    @Test
    fun showsOneNonXhttpPrimaryNodeWhenCountryMetadataIsMissing() {
        val servers = listOf(
            ServerNode(
                nodeCode = "primary-reality",
                country = "Сервер",
                countryCode = "",
                protocol = "VLESS Reality",
                displayName = "Сервер • VLESS Reality",
                network = "tcp"
            ),
            ServerNode(
                nodeCode = "mobile-xhttp",
                country = "Сервер",
                countryCode = "",
                protocol = "VLESS Reality",
                network = "xhttp"
            )
        )

        val selected = ManualServerChoicesPolicy.select(
            servers = servers,
            isRussian = true,
            isXhttp = { it.network == "xhttp" || it.network == "splithttp" }
        )

        assertEquals(listOf("primary-reality"), selected.map { it.nodeCode })
        assertEquals(listOf("Сервер • VLESS Reality"), selected.map { it.displayName })
    }

    @Test
    fun keepsPickerEmptyWhenOnlyMobileXhttpNodesAreAvailable() {
        val servers = listOf(
            ServerNode(
                nodeCode = "mobile-xhttp",
                country = "Сервер",
                countryCode = "",
                protocol = "VLESS Reality",
                network = "xhttp"
            )
        )

        val selected = ManualServerChoicesPolicy.select(
            servers = servers,
            isRussian = true,
            isXhttp = { it.network == "xhttp" || it.network == "splithttp" }
        )

        assertEquals(emptyList<String>(), selected.map { it.nodeCode })
    }

    @Test
    fun englishPickerUsesLocalizedCountryNamesAndExcludesXhttpAliases() {
        val servers = listOf(
            ServerNode(nodeCode = "de-split", country = "Germany", countryCode = "DE", protocol = "VLESS Reality", network = "splithttp"),
            ServerNode(nodeCode = "de-tcp", country = "Germany", countryCode = "DE", protocol = "VLESS Reality", network = "tcp")
        )

        val selected = ManualServerChoicesPolicy.select(
            servers = servers,
            isRussian = false,
            isXhttp = { it.network == "xhttp" || it.network == "splithttp" }
        )

        assertEquals(listOf("Germany"), selected.map { it.displayName })
        assertEquals(listOf("de-tcp"), selected.map { it.nodeCode })
    }
}
