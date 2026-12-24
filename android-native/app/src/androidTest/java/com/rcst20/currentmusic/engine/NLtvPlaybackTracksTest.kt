@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NLtvPlaybackTracksTest {
    @Test fun returnsActuallySelectedAudioAndIgnoresSelectedVideo() {
        val video = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()
        val firstAudio = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(44100).setChannelCount(2).build()
        val selectedAudio = firstAudio.buildUpon().setSampleRate(48000).setChannelCount(6).build()
        val videoGroup = Tracks.Group(TrackGroup("video", video), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true))
        val audioGroup = Tracks.Group(TrackGroup("audio", firstAudio, selectedAudio), false,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED), booleanArrayOf(false, true))
        assertSame(selectedAudio, Tracks(listOf(videoGroup, audioGroup)).selectedAudio())
    }

    @Test fun emptyOrUnselectedAudioHasNoFormat() {
        val audio = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()
        val group = Tracks.Group(TrackGroup("audio", audio), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false))
        assertNull(Tracks.EMPTY.selectedAudio())
        assertNull(Tracks(listOf(group)).selectedAudio())
    }
}
