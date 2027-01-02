package pl.hejtownik.core.di

import org.koin.core.module.Module
import org.koin.dsl.module
import pl.hejtownik.core.repo.AccountImagesRepository
import pl.hejtownik.core.repo.AccountSettingsRepository
import pl.hejtownik.core.repo.ChristmasGiftRepository
import pl.hejtownik.core.repo.HejtoChristmasGiftRepository
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.HejtoCommunityRepository
import pl.hejtownik.core.repo.HejtoConversationRepository
import pl.hejtownik.core.repo.HejtoAccountImagesRepository
import pl.hejtownik.core.repo.HejtoAccountSettingsRepository
import pl.hejtownik.core.repo.HejtoNotificationRepository
import pl.hejtownik.core.repo.HejtoPostRepository
import pl.hejtownik.core.repo.EngagedPeopleRepository
import pl.hejtownik.core.repo.HejtoEngagedPeopleRepository
import pl.hejtownik.core.repo.HejtoReactionRepository
import pl.hejtownik.core.repo.ReactionRepository
import pl.hejtownik.core.repo.HejtoReportRepository
import pl.hejtownik.core.repo.HejtoTagRepository
import pl.hejtownik.core.repo.HejtoUserRepository
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.HejtoQuestRepository
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.QuestRepository
import pl.hejtownik.core.repo.ReportRepository
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository

fun contentModule(): Module = module {
    single<PostRepository> { HejtoPostRepository(get()) }
    single<ReactionRepository> { HejtoReactionRepository(get()) }
    single<EngagedPeopleRepository> { HejtoEngagedPeopleRepository(get(), get()) }
    single<UserRepository> { HejtoUserRepository(get()) }
    single<TagRepository> { HejtoTagRepository(get()) }
    single<CommunityRepository> { HejtoCommunityRepository(get()) }
    single<NotificationRepository> { HejtoNotificationRepository(get()) }
    single<AccountSettingsRepository> { HejtoAccountSettingsRepository(get()) }
    single<AccountImagesRepository> { HejtoAccountImagesRepository(get()) }
    single<ReportRepository> { HejtoReportRepository(get()) }
    single<ConversationRepository> { HejtoConversationRepository(get()) }
    single<ChristmasGiftRepository> { HejtoChristmasGiftRepository(get()) }
    single<QuestRepository> { HejtoQuestRepository(get()) }
}
