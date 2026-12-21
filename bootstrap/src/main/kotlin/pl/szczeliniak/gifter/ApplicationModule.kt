package pl.szczeliniak.gifter

import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.onClose
import pl.szczeliniak.gifter.adapters.http.HealthHandler
import pl.szczeliniak.gifter.adapters.http.HttpRouter
import pl.szczeliniak.gifter.adapters.http.HttpSettings
import pl.szczeliniak.gifter.adapters.http.OpenApiRouter
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.RedisRateLimiter
import pl.szczeliniak.gifter.adapters.http.handlers.AcceptFriendRequestHandler
import pl.szczeliniak.gifter.adapters.http.handlers.CancelWishlistReservationHandler
import pl.szczeliniak.gifter.adapters.http.handlers.ChangePasswordHandler
import pl.szczeliniak.gifter.adapters.http.handlers.ConfirmWishlistReservationHandler
import pl.szczeliniak.gifter.adapters.http.handlers.CreateFriendRequestHandler
import pl.szczeliniak.gifter.adapters.http.handlers.CreateWishlistItemHandler
import pl.szczeliniak.gifter.adapters.http.handlers.DeleteFriendRequestHandler
import pl.szczeliniak.gifter.adapters.http.handlers.DeleteUserHandler
import pl.szczeliniak.gifter.adapters.http.handlers.DeleteWishlistItemHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetDashboardHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetFriendRequestsHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetFriendsHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetGiftsHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetMyWishlistHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetReservationsHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetUserHandler
import pl.szczeliniak.gifter.adapters.http.handlers.GetWishlistHandler
import pl.szczeliniak.gifter.adapters.http.handlers.LoginHandler
import pl.szczeliniak.gifter.adapters.http.handlers.LogoutHandler
import pl.szczeliniak.gifter.adapters.http.handlers.RegisterHandler
import pl.szczeliniak.gifter.adapters.http.handlers.RemoveFriendHandler
import pl.szczeliniak.gifter.adapters.http.handlers.RequestPasswordResetHandler
import pl.szczeliniak.gifter.adapters.http.handlers.ResendFriendRequestHandler
import pl.szczeliniak.gifter.adapters.http.handlers.ResendVerificationHandler
import pl.szczeliniak.gifter.adapters.http.handlers.ReserveWishlistItemHandler
import pl.szczeliniak.gifter.adapters.http.handlers.ResetPasswordHandler
import pl.szczeliniak.gifter.adapters.http.handlers.UpdateUserHandler
import pl.szczeliniak.gifter.adapters.http.handlers.UpdateWishlistItemHandler
import pl.szczeliniak.gifter.adapters.http.handlers.UpdateWishlistReservationDateHandler
import pl.szczeliniak.gifter.adapters.http.handlers.VerifyEmailHandler
import pl.szczeliniak.gifter.adapters.mail.BackgroundMailer
import pl.szczeliniak.gifter.adapters.mail.SmtpMailer
import pl.szczeliniak.gifter.adapters.persistence.Database
import pl.szczeliniak.gifter.adapters.persistence.JdbiAccessTokenRepository
import pl.szczeliniak.gifter.adapters.persistence.JdbiEmailTokenRepository
import pl.szczeliniak.gifter.adapters.persistence.JdbiFriendRepository
import pl.szczeliniak.gifter.adapters.persistence.JdbiGiftRepository
import pl.szczeliniak.gifter.adapters.persistence.JdbiReservationRepository
import pl.szczeliniak.gifter.adapters.persistence.JdbiUserRepository
import pl.szczeliniak.gifter.adapters.persistence.JdbiWishlistRepository
import pl.szczeliniak.gifter.adapters.security.Argon2PasswordHasher
import pl.szczeliniak.gifter.adapters.security.RandomTokenGenerator
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import pl.szczeliniak.gifter.core.port.inbound.DashboardUseCase
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase
import pl.szczeliniak.gifter.core.port.inbound.GiftUseCase
import pl.szczeliniak.gifter.core.port.inbound.PasswordResetUseCase
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase
import pl.szczeliniak.gifter.core.port.outbound.AccessTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.GiftRepository
import pl.szczeliniak.gifter.core.port.outbound.HealthCheck
import pl.szczeliniak.gifter.core.port.outbound.IdGenerator
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import pl.szczeliniak.gifter.core.usecase.AuthenticationService
import pl.szczeliniak.gifter.core.usecase.DashboardService
import pl.szczeliniak.gifter.core.usecase.FriendRequestService
import pl.szczeliniak.gifter.core.usecase.FriendService
import pl.szczeliniak.gifter.core.usecase.GiftService
import pl.szczeliniak.gifter.core.usecase.PasswordResetService
import pl.szczeliniak.gifter.core.usecase.ProfileService
import pl.szczeliniak.gifter.core.usecase.RegistrationService
import pl.szczeliniak.gifter.core.usecase.ReservationService
import pl.szczeliniak.gifter.core.usecase.WishlistService
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.random.Random

fun applicationModule(config: AppConfig): Module =
  module {
    infrastructure(config)
    accounts()
    friends()
    wishlists()
    reservations()
    gifts()
    dashboard()
    http(config)
  }

private fun Module.infrastructure(config: AppConfig) {
  single<Clock> { Clock.systemUTC() }
  single { IdGenerator { UUID.randomUUID() } }
  single<ExecutorService> { Executors.newVirtualThreadPerTaskExecutor() }
  single { config.database }
  single { Database(get()) } onClose { it?.close() }
  single<HealthCheck> { get<Database>() }
  single { BackgroundMailer(SmtpMailer(config = config.smtp, appUrl = config.appUrl)) } bind Mailer::class
  single<PasswordHasher> { Argon2PasswordHasher() }
  single<TokenGenerator> { RandomTokenGenerator() }
  single { RedisRateLimiter(config.redis) } onClose { it?.close() }
  single<RateLimiter> { get<RedisRateLimiter>() }
}

private fun Module.accounts() {
  single<UserRepository> { JdbiUserRepository(get()) }
  single<EmailTokenRepository> { JdbiEmailTokenRepository(get()) }
  single<AccessTokenRepository> { JdbiAccessTokenRepository(get()) }
  single<RegistrationUseCase> {
    RegistrationService(
      users = get(),
      tokens = get(),
      passwords = get(),
      tokenGenerator = get(),
      ids = get(),
      mailer = get(),
      clock = get(),
      random = Random.Default,
    )
  }
  single<AuthenticationUseCase> {
    AuthenticationService(
      users = get(),
      tokens = get(),
      emailTokens = get(),
      passwords = get(),
      tokenGenerator = get(),
      clock = get(),
    )
  }
  single<PasswordResetUseCase> {
    PasswordResetService(
      users = get(),
      tokens = get(),
      passwords = get(),
      tokenGenerator = get(),
      mailer = get(),
      clock = get(),
    )
  }
  single<ProfileUseCase> { ProfileService(users = get(), passwords = get()) }
  singleOf(::RegisterHandler) bind OperationHandler::class
  singleOf(::VerifyEmailHandler) bind OperationHandler::class
  singleOf(::ResendVerificationHandler) bind OperationHandler::class
  singleOf(::LoginHandler) bind OperationHandler::class
  singleOf(::LogoutHandler) bind OperationHandler::class
  singleOf(::RequestPasswordResetHandler) bind OperationHandler::class
  singleOf(::ResetPasswordHandler) bind OperationHandler::class
  singleOf(::GetUserHandler) bind OperationHandler::class
  singleOf(::UpdateUserHandler) bind OperationHandler::class
  singleOf(::ChangePasswordHandler) bind OperationHandler::class
  singleOf(::DeleteUserHandler) bind OperationHandler::class
}

private fun Module.friends() {
  single<FriendRepository> { JdbiFriendRepository(get()) }
  single<FriendUseCase> { FriendService(friends = get(), clock = get()) }
  single<FriendRequestUseCase> {
    FriendRequestService(users = get(), friends = get(), mailer = get(), ids = get(), clock = get())
  }
  singleOf(::GetFriendsHandler) bind OperationHandler::class
  singleOf(::RemoveFriendHandler) bind OperationHandler::class
  singleOf(::GetFriendRequestsHandler) bind OperationHandler::class
  singleOf(::CreateFriendRequestHandler) bind OperationHandler::class
  singleOf(::ResendFriendRequestHandler) bind OperationHandler::class
  singleOf(::AcceptFriendRequestHandler) bind OperationHandler::class
  singleOf(::DeleteFriendRequestHandler) bind OperationHandler::class
}

private fun Module.wishlists() {
  single<WishlistRepository> { JdbiWishlistRepository(get()) }
  single<WishlistUseCase> {
    WishlistService(
      items = get(),
      users = get(),
      friends = get(),
      reservations = get(),
      gifts = get(),
      ids = get(),
      clock = get(),
    )
  }
  singleOf(::GetMyWishlistHandler) bind OperationHandler::class
  singleOf(::GetWishlistHandler) bind OperationHandler::class
  singleOf(::CreateWishlistItemHandler) bind OperationHandler::class
  singleOf(::UpdateWishlistItemHandler) bind OperationHandler::class
  singleOf(::DeleteWishlistItemHandler) bind OperationHandler::class
}

private fun Module.reservations() {
  single<ReservationRepository> { JdbiReservationRepository(get()) }
  single<ReservationUseCase> { ReservationService(reservations = get(), items = get(), ids = get(), clock = get()) }
  singleOf(::GetReservationsHandler) bind OperationHandler::class
  singleOf(::ReserveWishlistItemHandler) bind OperationHandler::class
  singleOf(::UpdateWishlistReservationDateHandler) bind OperationHandler::class
  singleOf(::ConfirmWishlistReservationHandler) bind OperationHandler::class
  singleOf(::CancelWishlistReservationHandler) bind OperationHandler::class
}

private fun Module.gifts() {
  single<GiftRepository> { JdbiGiftRepository(get()) }
  single<GiftUseCase> { GiftService(get()) }
  singleOf(::GetGiftsHandler) bind OperationHandler::class
}

private fun Module.dashboard() {
  single<DashboardUseCase> { DashboardService(friends = get(), items = get(), reservations = get(), clock = get()) }
  singleOf(::GetDashboardHandler) bind OperationHandler::class
}

private fun Module.http(config: AppConfig) {
  single { HealthHandler(healthCheck = get(), executor = get<ExecutorService>()) }
  single {
    OpenApiRouter(
      handlers = getAll<OperationHandler>(),
      executor = get<ExecutorService>(),
      authentication = get(),
      rateLimiter = get(),
    )
  }
  single {
    val settings =
      HttpSettings(
        trustedProxyHops = config.trustedProxyHops,
        corsOrigins = config.corsOrigins,
        hsts = config.appUrl.startsWith("https://"),
        swaggerEnabled = config.swaggerEnabled,
      )
    HttpRouter(apiRouter = get(), health = get(), settings = settings)
  }
}
