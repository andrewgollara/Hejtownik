package pl.hejtownik.android.profileimages

import pl.hejtownik.core.repo.AccountImageSlot

enum class ProfileImageKind(val slot: AccountImageSlot, val targetWidth: Int, val targetHeight: Int) {
    Avatar(AccountImageSlot.Avatar, 512, 512),
    Banner(AccountImageSlot.Background, 1500, 500),
    Userbar(AccountImageSlot.Userbar, 1000, 200),
}
