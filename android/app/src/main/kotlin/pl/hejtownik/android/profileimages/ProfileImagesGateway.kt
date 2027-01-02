package pl.hejtownik.android.profileimages

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.AccountImagesRepository
import pl.hejtownik.core.repo.PostRepository

interface ProfileImagesGateway {
    suspend fun upload(kind: ProfileImageKind, image: FittedImage): ApiResult<UploadedImage>

    suspend fun apply(kind: ProfileImageKind, uploadUuid: String): ApiResult<Unit>

    suspend fun refreshAccount()
}

class RepositoryProfileImagesGateway(
    private val posts: PostRepository,
    private val images: AccountImagesRepository,
    private val refresh: suspend () -> Unit,
) : ProfileImagesGateway {

    override suspend fun upload(kind: ProfileImageKind, image: FittedImage): ApiResult<UploadedImage> =
        posts.uploadImage(image.bytes, image.filename, image.mime, kind.slot.uploadTarget)

    override suspend fun apply(kind: ProfileImageKind, uploadUuid: String): ApiResult<Unit> = images.change(kind.slot, uploadUuid)

    override suspend fun refreshAccount() = refresh()
}
