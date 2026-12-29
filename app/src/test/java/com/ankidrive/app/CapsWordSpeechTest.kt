package com.ankidrive.app

import com.ankidrive.app.anki.CapsWordSpeech
import com.ankidrive.app.anki.MedicalTextCleaner
import org.junit.Assert.assertEquals
import org.junit.Test

class CapsWordSpeechTest {

    private fun n(s: String) = CapsWordSpeech.normalize(s)

    @Test
    fun `long capitalised words are read as words`() {
        assertEquals("the most common cause", n("the MOST COMMON cause"))
        assertEquals("increased preload", n("increased PRELOAD"))
        assertEquals("strength of contraction", n("STRENGTH of CONTRACTION"))
        assertEquals("chronic schwann cells", n("CHRONIC SCHWANN cells"))
        assertEquals("except in sepsis", n("EXCEPT in SEPSIS"))
    }

    @Test
    fun `short common words are read as words`() {
        assertEquals("Which current produces phase 0", n("Which current produces PHASE 0"))
        assertEquals("does not cross the placenta", n("does NOT cross the placenta"))
        assertEquals("both are true", n("BOTH are TRUE"))
        assertEquals("don't give", n("DON'T give"))
    }

    @Test
    fun `abbreviations and receptors are still spelled out`() {
        assertEquals("NMDA and AMPA receptors", n("NMDA and AMPA receptors"))
        assertEquals("GABA", n("GABA"))
        assertEquals("ECG shows NSTEMI", n("ECG shows NSTEMI"))
        assertEquals("GPIIBIIIA", n("GPIIBIIIA"))
        assertEquals("NSAIDS", n("NSAIDS"))
        assertEquals("MRCP and ERCP", n("MRCP and ERCP"))
    }

    @Test
    fun `short words that are also medical abbreviations are left alone`() {
        // Nitric oxide, aortic stenosis, acute lymphoblastic leukaemia, carbon monoxide.
        assertEquals("NO AS ALL CO PE MR", n("NO AS ALL CO PE MR"))
    }

    @Test
    fun `tokens joined to digits or lower case are untouched`() {
        assertEquals("5HT3 AT1 NSAIDs mAb ANZCA's", n("5HT3 AT1 NSAIDs mAb ANZCA's"))
    }

    @Test
    fun `cleaner applies it to speech but not display`() {
        val html = "Drug of CHOICE is NOT ketamine (NMDA antagonist)"
        assertEquals("Drug of choice is not ketamine (NMDA antagonist)", MedicalTextCleaner.cleanForSpeech(html))
        assertEquals(html, MedicalTextCleaner.cleanForDisplay(html))
    }
}
