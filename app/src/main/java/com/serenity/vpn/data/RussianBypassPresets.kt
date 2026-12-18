package com.serenity.vpn.data

/**
 * Curated Russian banking, government, marketplace, and telecom package names
 * for one-tap `VpnService.Builder.addDisallowedApplication()` bypass.
 */
object RussianBypassPresets {
    val DEFAULT_PACKAGES: Set<String> = linkedSetOf(
        // Government
        "ru.rostel", // Госуслуги
        "ru.gosuslugi.culture",
        "ru.nalog.lkfl",
        // Major banks
        "ru.sberbankmobile",
        "com.idamob.tinkoff.android",
        "ru.alfabank.mobile.android",
        "ru.vtb24.mobilebanking.android",
        "ru.gazprombank.android.mobilebank.app",
        "ru.mw", // Raiffeisenbank
        "ru.sovcombank.halva.v1",
        "ru.rosbank.android",
        "com.openwaygroup.ip.mobile.android",
        "ru.mts.money",
        // Marketplaces & delivery
        "ru.ozon.app.android",
        "com.wildberries.ru",
        "ru.beru.android",
        "com.avito.android",
        // Telecom & services
        "ru.mts.mymts",
        "ru.megafon.mlk",
        "ru.beeline.services",
        "ru.tele2.mytele2",
        "ru.yandex.taxi",
        "ru.yandex.yandexmaps",
    )
}
