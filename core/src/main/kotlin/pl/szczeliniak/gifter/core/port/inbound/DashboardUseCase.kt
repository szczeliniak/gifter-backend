package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Dashboard
import java.util.UUID

interface DashboardUseCase {
  fun dashboard(userId: UUID): Dashboard
}
