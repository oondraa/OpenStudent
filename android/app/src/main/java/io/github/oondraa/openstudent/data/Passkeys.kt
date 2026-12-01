package io.github.oondraa.openstudent.data

import android.app.Activity
import androidx.credentials.CreateCredentialResponse
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException

/** The student closed the phone's passkey dialog: not an error worth a red message. */
class PasskeyCancelled : Exception("cancelled")

/** This phone has no passkey of the site (none saved, or none synced to it). */
class NoPasskey : Exception("no_passkey")

/**
 * Passkeys through Android's Credential Manager. The Worker's WebAuthn options go in as they are, the signed response
 * goes back as it is: the same ceremony as the web app's, with this app's signing key standing in for the site's
 * origin (the site lists the app in /.well-known/assetlinks.json, the Worker accepts the app's origin).
 */
object Passkeys {
    suspend fun signIn(activity: Activity) {
        val options = Api.passkeyLoginOptions()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, GetCredentialRequest(listOf(GetPublicKeyCredentialOption(options))))
        } catch (e: GetCredentialCancellationException) {
            throw PasskeyCancelled()
        } catch (e: NoCredentialException) {
            throw NoPasskey()
        } catch (e: GetCredentialException) {
            throw ApiError("passkey_device", 0)
        }
        val credential = result.credential as? PublicKeyCredential ?: throw ApiError("passkey_device", 0)
        Api.passkeyLogin(credential.authenticationResponseJson)
    }

    suspend fun add(activity: Activity) {
        val options = Api.passkeyAddOptions()
        val response: CreateCredentialResponse = try {
            CredentialManager.create(activity).createCredential(activity, CreatePublicKeyCredentialRequest(options))
        } catch (e: CreateCredentialCancellationException) {
            throw PasskeyCancelled()
        } catch (e: CreateCredentialException) {
            throw ApiError(if (e.type.contains("InvalidState", ignoreCase = true)) "passkey_exists" else "passkey_device", 0)
        }
        val created = response as? CreatePublicKeyCredentialResponse ?: throw ApiError("passkey_device", 0)
        Api.passkeyAdd(created.registrationResponseJson)
    }
}
