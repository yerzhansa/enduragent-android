package icu.enduragent.android

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import kotlinx.coroutines.tasks.await

class PlayIntegrityAttestor(
    private val cloudProjectNumber: Long,
    private val requestToken: suspend (nonce: String) -> String,
) : IntegrityAttestor {
    constructor(context: Context, cloudProjectNumber: Long) : this(
        cloudProjectNumber,
        requestToken = { nonce ->
            val app = context.applicationContext
            IntegrityManagerFactory.create(app)
                .requestIntegrityToken(
                    IntegrityTokenRequest.builder()
                        .setNonce(nonce)
                        .setCloudProjectNumber(cloudProjectNumber)
                        .build(),
                )
                .await()
                .token()
        },
    )

    override suspend fun attest(attemptId: GrantAttemptId): IntegrityToken {
        if (cloudProjectNumber <= 0L) error("Play Integrity unavailable")
        val raw = requestToken(attemptId.playNonce())
        return IntegrityToken.parse(raw) ?: error("Play Integrity unavailable")
    }
}
