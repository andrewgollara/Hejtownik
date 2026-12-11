package pl.hejtownik.android.profile

import pl.hejtownik.core.repo.ProfilePosts

enum class ProfileView(val posts: ProfilePosts?) {
    Posts(ProfilePosts.Added),
    CommentedPosts(ProfilePosts.Commented),
    LikedPosts(ProfilePosts.Liked),
    Comments(null),
}
