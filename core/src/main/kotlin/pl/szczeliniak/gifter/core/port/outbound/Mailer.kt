package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.Mail

fun interface Mailer {
  fun send(mail: Mail)
}
