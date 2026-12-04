package com.alberto.velo

import org.junit.Assert.*
import org.junit.Test

class RoamingPolicyTest {
    private val home = CellularLink(roaming = false, hasIpv4 = false, hasNat64 = false)
    private val stranded = CellularLink(roaming = true, hasIpv4 = false, hasNat64 = false)
    private val roamingV4 = CellularLink(roaming = true, hasIpv4 = true, hasNat64 = false)
    private val roamingNat64 = CellularLink(roaming = true, hasIpv4 = false, hasNat64 = true)
    private val hour = 3_600_000L

    @Test fun onlyRoamingWithoutAnyPathToIpv4IsStranded() {
        assertTrue(stranded.stranded)
        assertFalse(home.stranded); assertFalse(roamingV4.stranded); assertFalse(roamingNat64.stranded)
        assertFalse(RoamingPolicy.stranded(emptyList()))
        assertTrue(RoamingPolicy.stranded(listOf(roamingV4, stranded)))
    }
    @Test fun firstDetectionNotifiesAndRemembersWhen() {
        val step = RoamingPolicy.step(listOf(stranded), RoamingAlert(), 1000)
        assertTrue(step.notify); assertFalse(step.clear); assertEquals(RoamingAlert(true, 1000), step.alert)
    }
    @Test fun sameEpisodeDoesNotNotifyAgainBeforeADay() {
        val alert = RoamingAlert(true, 1000)
        val step = RoamingPolicy.step(listOf(stranded), alert, 1000 + 23 * hour)
        assertFalse(step.notify); assertEquals(alert, step.alert)
    }
    @Test fun persistentFaultRemindsAfterADay() {
        val step = RoamingPolicy.step(listOf(stranded), RoamingAlert(true, 1000), 1000 + RoamingPolicy.REPEAT_MS)
        assertTrue(step.notify); assertEquals(1000 + RoamingPolicy.REPEAT_MS, step.alert.notifiedAt)
    }
    @Test fun clockSetBackDoesNotSilenceTheAlertForever() { assertTrue(RoamingPolicy.step(listOf(stranded), RoamingAlert(true, 50 * hour), hour).notify) }
    @Test fun healthyMobileDataClearsTheEpisode() {
        val step = RoamingPolicy.step(listOf(roamingV4), RoamingAlert(true, 1000), 2000)
        assertTrue(step.clear); assertFalse(step.notify); assertEquals(RoamingAlert(), step.alert)
        assertFalse(RoamingPolicy.step(listOf(home), RoamingAlert(), 2000).clear)
    }
    @Test fun withoutMobileDataNothingIsDecided() {
        val alert = RoamingAlert(true, 1000)
        val step = RoamingPolicy.step(emptyList(), alert, 5000)
        assertFalse(step.notify); assertFalse(step.clear); assertEquals(alert, step.alert)
    }
    @Test fun faultAfterARepairStartsANewEpisode() {
        val repaired = RoamingPolicy.step(listOf(roamingV4), RoamingAlert(true, 1000), 2000).alert
        assertTrue(RoamingPolicy.step(listOf(stranded), repaired, 3000).notify)
    }
    @Test fun statusNamesEachSituation() {
        assertTrue("no hay datos" in RoamingPolicy.status(emptyList()))
        assertTrue("sin IPv4" in RoamingPolicy.status(listOf(stranded)))
        assertTrue("Correcto" in RoamingPolicy.status(listOf(roamingNat64)))
        assertTrue("sin itinerancia" in RoamingPolicy.status(listOf(home)))
    }
    @Test fun settingDefaultsOnAndSurvivesBackupRoundTrip() {
        assertTrue(Settings().roamingWatch)
        assertTrue(Codec.decode(Codec.encode(State()).apply { getJSONObject("settings").remove("roamingWatch") }).settings.roamingWatch)
        assertFalse(Codec.decode(Codec.encode(State(settings = Settings(roamingWatch = false)))).settings.roamingWatch)
    }
}
