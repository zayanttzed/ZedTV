package com.zedtv.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
  @Test
  fun hmacChallengeResponseVerifiesAndRejectsTampering() {
    val token = CryptoAuth.generateToken()
    val nonce = CryptoAuth.generateNonce()
    val deviceId = CryptoAuth.generateDeviceId()
    val proof = CryptoAuth.computeAuthProof(token, nonce, deviceId)

    assertTrue(CryptoAuth.verifyAuthProof(token, nonce, deviceId, proof))
    assertFalse(CryptoAuth.verifyAuthProof(token, nonce + "x", deviceId, proof))
    assertFalse(CryptoAuth.verifyAuthProof("wrong-token", nonce, deviceId, proof))
    assertFalse(CryptoAuth.verifyAuthProof(token, nonce, "other-device", proof))
  }

  @Test
  fun pairingPinIsSixDigitsAndFingerprintDeterministic() {
    val pin = CryptoAuth.generatePairingPin()
    assertEquals(6, pin.length)
    assertTrue(pin.all(Char::isDigit))
    val fp1 = CryptoAuth.fingerprint("tv-1", "tok-abc")
    val fp2 = CryptoAuth.fingerprint("tv-1", "tok-abc")
    assertEquals(fp1, fp2)
    assertEquals(14, fp1.length) // XXXX-XXXX-XXXX
  }

  @Test
  fun qrPairingPayloadRoundTripsUriAndRejectsInvalid() {
    val original = QrPairingPayload(
      host = "192.168.1.55",
      port = 8765,
      pin = "654321",
      tvId = "tv_living_room",
      tvName = "Living Room TV"
    )
    val uri = original.toPairingUri()
    val parsed = QrPairingPayload.parse(uri)
    assertNotNull(parsed)
    assertEquals(original, parsed)

    assertNull(QrPairingPayload.parse("https://example.com/pair?h=1.2.3.4"))
    assertNull(QrPairingPayload.parse("zedtv://pair?h=192.168.1.1&pin=12"))
    assertNull(QrPairingPayload.parse("not-a-uri"))
  }

  @Test
  fun controlMessagesSerializePolymorphically() {
    val messages: List<ControlMessage> = listOf(
      ControlMessage.Ping(id = 42L, sentAtMs = 123456L),
      ControlMessage.RemoteKeyCommand(RemoteKey.PLAY_PAUSE, longPress = false),
      ControlMessage.TouchpadMove(12.5f, -4.0f),
      ControlMessage.TextInput("hello world", append = true),
      ControlMessage.KeypadDigit("7"),
      ControlMessage.PhotoShow(
        photos = listOf(PhotoItem("p1", "Sunset.jpg", "http://10.0.0.2:8765/f", "photos/Sunset.jpg", 1024)),
        startIndex = 0,
        slideshow = true
      ),
      ControlMessage.VideoPlay(
        title = "Demo.mp4",
        url = "http://10.0.0.2:8765/v",
        subtitles = listOf(SubtitleTrackRef("s1", "English", "http://10.0.0.2:8765/s.srt"))
      ),
      ControlMessage.MusicPlay(
        tracks = listOf(TrackItem("t1", "Track 1", "Artist", "Album", "http://10.0.0.2:8765/m.mp3")),
        startIndex = 0,
        shuffle = true
      ),
      ControlMessage.RtcOffer("v=0\r\n", "phone-1"),
      ControlMessage.RtcIceCandidate("0", 0, "candidate:1", "phone-1"),
      ControlMessage.PlaybackState(PlaybackSnapshot(mode = ReceiverMode.VIDEO, isPlaying = true, volumePercent = 70))
    )

    for (msg in messages) {
      val json = ZedProtocolJson.encodeToString(ControlMessage.serializer(), msg)
      val decoded = ZedProtocolJson.decodeFromString(ControlMessage.serializer(), json)
      assertEquals(msg, decoded)
    }
  }
}
