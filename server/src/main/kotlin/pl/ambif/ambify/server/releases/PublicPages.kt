package pl.ambif.ambify.server.releases

import io.ktor.http.ContentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * 0.8.3: the two public pages Google requires before the OAuth app ("Kalendarz Google") can be published —
 * the home page and the privacy policy. Same look as "Lista zmian". Text accepted by Michał on 17.12.2026.
 */
object PublicPaths {
    const val HOME = "/"
    const val PRIVACY = "/prywatnosc"
}

private const val CONTACT_NAME = "Michał Pacak"
private const val CONTACT_EMAIL = "michal@pacak.waw.pl"
private const val MAIL = """<a href="mailto:$CONTACT_EMAIL">$CONTACT_EMAIL</a>"""

fun Route.publicPages() {
    val html = ContentType.Text.Html.withParameter("charset", "utf-8")
    get(PublicPaths.HOME) { call.respondText(homePage(), html) }
    get(PublicPaths.PRIVACY) { call.respondText(privacyPage(), html) }
}

private fun page(title: String, subtitle: String, content: String) = """<!doctype html>
<html lang="pl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>$title</title>
<style>
body{margin:0;background:#121214;color:#F1ECE0;font-family:Roboto,system-ui,sans-serif}
main{max-width:560px;margin:0 auto;padding:28px 16px 32px;display:flex;flex-direction:column;gap:18px}
.logo{text-align:center;font-size:34px;font-weight:700;letter-spacing:4px;color:#E6C65C;margin:0}
.sub{text-align:center;color:#A9A9B1;margin:6px 0 0;font-size:14px}
.card{border:1px solid #8C7322;border-radius:20px;background:linear-gradient(180deg,#232327,#19191C);padding:20px;display:flex;flex-direction:column;gap:10px}
.label{font-size:12px;font-weight:700;letter-spacing:1.6px;color:#E6C65C;margin:0}
p{margin:0;font-size:15px;line-height:1.5;color:#E4DFD3}
.muted{color:#A9A9B1;font-size:13px}
ul{margin:0;padding-left:20px;display:flex;flex-direction:column;gap:6px;font-size:15px;line-height:1.5;color:#E4DFD3}
a{color:#F7E08A}
.foot{text-align:center}
</style>
</head>
<body>
<main>
<div><p class="logo">AMBiFy</p><p class="sub">$subtitle</p></div>
$content
</main>
</body>
</html>
"""

internal fun homePage() = page(
    "AMBiFy",
    "Aplikacja rodzinna",
    """<section class="card">
<p>Prywatna aplikacja rodzinna na telefony z Androidem: listy, kalendarz, plan lekcji i czat dla grup domowników.</p>
<p>Dane są na serwerze domowym w Polsce, nie w chmurze firm zewnętrznych. Aplikacja nie jest dostępna w sklepie Google Play. Można z niej korzystać tylko na zaproszenie.</p>
</section>
<p class="muted foot"><a href="${PublicPaths.PRIVACY}">Polityka prywatności</a> · Kontakt: $MAIL</p>""",
)

internal fun privacyPage() = page(
    "Polityka prywatności AMBiFy",
    "Polityka prywatności · obowiązuje od 17.12.2026",
    """<section class="card">
<p class="label">KTO PRZETWARZA DANE</p>
<p>AMBiFy prowadzi prywatnie $CONTACT_NAME ($MAIL). Aplikacja jest przeznaczona dla rodziny i znajomych zaproszonych do grupy.</p>
</section>
<section class="card">
<p class="label">JAKIE DANE PRZECHOWUJEMY</p>
<ul>
<li>dane konta: imię, adres e-mail, hasło (zapisane w postaci zaszyfrowanej, nikt go nie zna);</li>
<li>treści dodawane w aplikacji: listy, wydarzenia, wiadomości, plan lekcji, zdjęcia i załączniki;</li>
<li>informacje techniczne potrzebne do działania: wersja aplikacji, zgłoszone błędy.</li>
</ul>
</section>
<section class="card">
<p class="label">KALENDARZ GOOGLE</p>
<p>Jeśli osoba z odpowiednim uprawnieniem podłączy do grupy kalendarz Google, AMBiFy:</p>
<ul>
<li>czyta i zmienia wydarzenia tylko w tym jednym, wybranym kalendarzu, żeby był taki sam jak kalendarz grupy w AMBiFy;</li>
<li>czyta listę kalendarzy konta wyłącznie po to, żeby pokazać je do wyboru;</li>
<li>może założyć nowy kalendarz, jeśli ktoś o to poprosi, i zarządzać tylko kalendarzami, które sam założył.</li>
</ul>
<p>Dostęp do Google jest zapisany na serwerze AMBiFy w postaci zaszyfrowanej. Danych z Google nie sprzedajemy ani nikomu nie przekazujemy, nie używamy do reklam ani do trenowania modeli sztucznej inteligencji.</p>
<p>Wykorzystanie informacji otrzymanych z interfejsów API Google jest zgodne z zasadami <a href="https://developers.google.com/terms/api-services-user-data-policy">Google API Services User Data Policy</a>, w tym z wymaganiami Limited Use.</p>
<p>Po odłączeniu kalendarza AMBiFy usuwa dostęp do Google. Dostęp można też w każdej chwili odebrać na stronie <a href="https://myaccount.google.com/permissions">myaccount.google.com/permissions</a>.</p>
</section>
<section class="card">
<p class="label">GDZIE SĄ DANE</p>
<p>Na serwerze domowym w Polsce, z kopią zapasową na domowym dysku sieciowym. Połączenie z aplikacją jest szyfrowane (HTTPS).</p>
<p>Powiadomienia na telefon idą przez usługę Firebase Cloud Messaging (Google) i zawierają tylko krótki tekst powiadomienia.</p>
</section>
<section class="card">
<p class="label">USUNIĘCIE DANYCH</p>
<p>Każdy może poprosić o usunięcie swojego konta i danych, pisząc na $MAIL. Usuwamy je w ciągu 30 dni.</p>
</section>
<section class="card">
<p class="label">ZMIANY</p>
<p>O zmianach tej polityki informujemy w opisie aktualizacji aplikacji („Co nowego”).</p>
</section>
<p class="muted foot"><a href="${PublicPaths.HOME}">AMBiFy</a></p>""",
)
