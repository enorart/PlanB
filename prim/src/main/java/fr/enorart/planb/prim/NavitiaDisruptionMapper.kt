package fr.enorart.planb.prim

import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.Disruption.Impact
import fr.enorart.planb.core.model.DisruptionEffect
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Convertit l'info trafic Navitia (`line_reports`) en [Disruption]. Fonction pure, sans réseau.
 * Constats du 14/11/2026 : la plupart des perturbations sont des pannes d'ascenseur (tag « Ascenseur ») ;
 * les sections sont données entre deux zones `stop_area:IDFM:N` ; un arrêt non desservi est donné par quai.
 */
object NavitiaDisruptionMapper {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    internal fun parseLineReports(body: String): LineReportsResponseDto =
        json.decodeFromString(LineReportsResponseDto.serializer(), body)

    internal fun toDisruptions(response: LineReportsResponseDto, zone: ZoneId = ZoneId.of("Europe/Paris")): List<Disruption> =
        response.disruptions.mapNotNull { toDisruption(it, zone) }.distinctBy { it.id }

    private fun toDisruption(dto: DisruptionDto, zone: ZoneId): Disruption? {
        val title = dto.messages.textOf("title") ?: dto.messages.textOf("notification") ?: return null
        val periods = dto.applicationPeriods.mapNotNull { p ->
            val begin = p.begin?.toInstant(zone) ?: return@mapNotNull null
            val end = p.end?.toInstant(zone) ?: return@mapNotNull null
            Disruption.Period(begin, end)
        }.sortedBy { it.begin }
        if (periods.isEmpty()) return null
        val cleanTitle = htmlToText(title)
        // Le texte complet commence parfois par le titre (RER C, 14/11/2026) : retiré pour ne pas le lire deux fois.
        val message = (dto.messages.textOf("web") ?: dto.messages.textOf("email"))?.let(::htmlToText)
            ?.removePrefix(cleanTitle)?.trim()
        return Disruption(
            id = dto.disruptionId ?: dto.id ?: return null,
            title = cleanTitle,
            message = message?.takeIf { it.isNotBlank() },
            effect = when (dto.severity?.effect) {
                "NO_SERVICE" -> DisruptionEffect.NO_SERVICE
                "REDUCED_SERVICE" -> DisruptionEffect.REDUCED_SERVICE
                "SIGNIFICANT_DELAYS" -> DisruptionEffect.DELAYS
                "DETOUR" -> DisruptionEffect.DETOUR
                else -> DisruptionEffect.OTHER
            },
            isWorks = dto.cause.equals("travaux", ignoreCase = true),
            accessibilityOnly = dto.tags.orEmpty().any { tag -> ACCESSIBILITY_TAGS.any { tag.contains(it, ignoreCase = true) } },
            periods = periods,
            impacts = dto.impactedObjects.mapNotNull(::toImpact).distinct(),
            updatedAt = dto.updatedAt?.toInstant(zone),
        )
    }

    private fun toImpact(dto: ImpactedObjectDto): Impact? {
        val pt = dto.ptObject ?: return null
        val id = pt.id ?: return null
        return when (pt.embeddedType) {
            "line" -> {
                val lineRef = NavitiaIds.primLineRef(id) ?: return null
                val section = dto.impactedSection ?: dto.impactedRailSection
                val from = section?.from?.id
                val to = section?.to?.id
                if (from != null && to != null) Impact.Section(lineRef, from, to) else Impact.WholeLine(lineRef)
            }
            "stop_area" -> Impact.Stop(zone = id, stopRef = null)
            // Quai : sa zone n'est pas fournie, mais son code monomodal donne la zone d'arrêt stop-monitoring.
            "stop_point" -> pt.stopPoint?.codes?.let(NavitiaIds::stopAreaRef)?.let { Impact.Stop(zone = null, stopRef = it) }
            else -> null   // réseau, parcours… : non utilisés
        }
    }

    private fun List<MessageDto>.textOf(type: String): String? =
        firstOrNull { type in it.channel?.types.orEmpty() && !it.text.isNullOrBlank() }?.text

    /** Texte des messages « web » : balises retirées, sauts de ligne gardés, entités décodées. */
    internal fun htmlToText(html: String): String = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: "" }
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    private fun String.toInstant(zone: ZoneId): Instant? =
        runCatching { LocalDateTime.parse(this, NavitiaIds.DATETIME).atZone(zone).toInstant() }.getOrNull()

    private val ACCESSIBILITY_TAGS = listOf("ascenseur", "escalier", "escalator")
}
