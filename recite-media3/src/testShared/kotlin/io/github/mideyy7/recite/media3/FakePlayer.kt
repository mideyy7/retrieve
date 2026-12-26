package io.github.mideyy7.recite.media3

import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** A player with a clock instead of sound, so tests control time through Robolectric's looper. */
internal class FakePlayer(vararg ids: String) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val items = ids.map { id ->
        MediaItemData.Builder(id).setMediaItem(MediaItem.Builder().setMediaId(id).build()).setDurationUs(3_600_000_000).build()
    }
    private var playing = false
    private var speed = 1f
    private var item = 0
    private var basePosition = 0L
    private var baseTime = SystemClock.elapsedRealtime()
    var seeks = 0
        private set

    private fun now() = if (playing) basePosition + ((SystemClock.elapsedRealtime() - baseTime) * speed).toLong() else basePosition

    private fun rebase(position: Long = now()) {
        basePosition = position
        baseTime = SystemClock.elapsedRealtime()
    }

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaylist(items)
        .setPlaybackState(Player.STATE_READY)
        .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackParameters(PlaybackParameters(speed))
        .setCurrentMediaItemIndex(item)
        .setContentPositionMs { now() }
        .build()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        rebase()
        playing = playWhenReady
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        rebase()
        speed = playbackParameters.speed
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        seeks++
        item = mediaItemIndex
        rebase(positionMs)
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()
}
