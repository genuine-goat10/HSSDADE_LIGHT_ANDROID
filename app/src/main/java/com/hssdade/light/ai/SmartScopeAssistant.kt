package com.hssdade.light.ai

import com.hssdade.light.data.ServiceItem

object SmartScopeAssistant {

    private val evWordRegex = Regex("""\bev\b""")

    fun buildDetailedLineItemDescription(
        item: ServiceItem,
        quantity: Int = 1,
        extraContext: String = ""
    ): Pair<String, String> {
        val qtyPrefix = if (quantity > 1) "(x$quantity) " else ""
        val nameLower = "${item.nameEs} ${item.nameEn}".lowercase()
        val isEv = evWordRegex.containsMatchIn(nameLower) || "cargador" in nameLower || "nema 14-50" in nameLower

        val specEs = when {
            "400a" in nameLower || "heavy-up" in nameLower ->
                "Actualización integral del servicio eléctrico principal a 400 amperios (sistema de doble panel). Este servicio proporciona la máxima capacidad de distribución para residencias grandes, expansiones futuras, múltiples equipos de aire acondicionado, piscinas y cargadores de vehículos eléctricos sin riesgo de sobrecarga. Incluye adecuación de acometida, montaje de gabinetes nuevos, transferencia y etiquetado claro de circuitos, breakers nuevos según NEC y actualización del sistema de puesta a tierra y unión (grounding & bonding)."

            "federal pacific" in nameLower || "zinsco" in nameLower || "antiguo" in nameLower || "obsolete" in nameLower ->
                "Reemplazo completo de tablero eléctrico obsoleto por un centro de carga moderno y certificado UL. Este servicio elimina riesgos críticos de sobrecalentamiento y fallas de disparo comunes en paneles antiguos, devolviendo la seguridad eléctrica a la propiedad y cumpliendo requisitos de aseguradoras. Incluye desmontaje seguro del gabinete anterior, montaje del panel nuevo, instalación de breakers listados, transferencia y etiquetado de todos los circuitos y verificación de puesta a tierra."

            "200a" in nameLower || "panel eléctrico principal" in nameLower || "100 amperios" in nameLower || "150 amperios" in nameLower ->
                "Reemplazo del panel eléctrico existente por un nuevo centro de carga de mayor capacidad y distribución (ej. 40/42 espacios/circuitos según capacidad). Este servicio permite eliminar la saturación del tablero actual, reorganizar y separar circuitos sobrecargados de forma segura y dejar espacios disponibles para futuras expansiones (como remodelaciones, cargadores de vehículos eléctricos, piscinas o nuevos equipos). Incluye desmontaje del panel anterior, montaje del nuevo gabinete, transferencia y etiquetado claro de todos los circuitos existentes, instalación de breakers nuevos según código vigente y verificación de la puesta a tierra."

            "subpanel" in nameLower ->
                "Instalación o reemplazo de subpanel eléctrico de distribución secundaria con alimentador dedicado. Este servicio descongestiona el panel principal y acerca la protección eléctrica a áreas específicas como garajes, ampliaciones, cocinas o talleres, facilitando futuras expansiones. Incluye montaje del gabinete, separación estricta de barras de neutro y tierra conforme al NEC, instalación de breakers requeridos, etiquetado completo y pruebas de voltaje y balanceo."

            "generador" in nameLower || "transfer switch" in nameLower || "interlock" in nameLower ->
                "Instalación de sistema de transferencia segura (Transfer Switch / Interlock Kit) y caja de entrada de potencia para generador de respaldo. Este servicio permite alimentar circuitos esenciales de la vivienda durante apagones de forma segura, evitando el retroceso de corriente hacia la red pública (backfeed). Incluye montaje de caja exterior resistente a la intemperie, interconexión en el panel con enclavamiento mecánico certificado, etiquetado y prueba operativa de transferencia."

            "sobretensiones" in nameLower || "surge" in nameLower ->
                "Instalación de supresor de sobretensiones (SPD) listado UL para protección contra picos de voltaje y descargas transitorias. Este servicio protege electrodomésticos sensibles, tarjetas electrónicas de equipos HVAC y sistemas del hogar frente a fluctuaciones de la red eléctrica. Incluye montaje con conductores cortos para máxima eficacia, conexión a breaker dedicado y verificación de indicadores de protección activa."

            "puesta a tierra" in nameLower || "ground" in nameLower || "varilla" in nameLower || "bonding" in nameLower ->
                "Actualización o instalación del sistema de puesta a tierra y unión equipotencial (Grounding & Bonding). Este servicio garantiza una ruta segura de descarga ante fallas eléctricas o rayos, estabilizando el voltaje y protegiendo tanto a las personas como a los equipos conectados. Incluye hincado de electrodos/varillas reglamentarias, abrazaderas listadas, conductor de cobre continuo al panel y verificación de continuidad."

            "breaker" in nameLower || "interruptor principal" in nameLower ->
                "Reemplazo o instalación de interruptor termomagnético (breaker) nuevo y compatible con el fabricante del tablero. Este servicio restablece la protección adecuada contra sobrecargas, cortocircuitos o fallas de arco/tierra (AFCI/GFCI según aplique), previniendo disparos falsos y sobrecalentamiento. Incluye inspección de la barra (bus), apriete con torque calibrado, etiquetado del circuito y prueba de operación."

            isEv ->
                "Instalación de circuito dedicado para cargador de vehículo eléctrico (Nivel 2) calculado para carga continua al 125% según NEC Art. 625. Este servicio garantiza carga rápida, estable y segura en casa sin comprometer el resto de la instalación eléctrica. Incluye conductor de cobre de calibre adecuado, breaker/protección requerida, toma industrial NEMA 14-50 o conexión directa (hardwire), fijación segura y pruebas de voltaje y continuidad bajo carga."

            "mini-split" in nameLower || "a/c" in nameLower || "hvac" in nameLower || "condensadora" in nameLower || "desconect" in nameLower || "manejadora" in nameLower || "heat pump" in nameLower ->
                "Suministro e instalación de alimentación eléctrica dedicada para equipo de climatización (A/C / Mini-Split / HVAC) conforme a los valores de placa (MCA/MOP). Este servicio asegura el arranque y operación confiable del compresor protegiéndolo contra caídas de tensión y sobrecargas. Incluye caja desconectadora dentro de línea de vista, tubería flexible liquidtight (whip) con conectores listados, breaker dedicado y verificación final de voltaje."

            "piscina" in nameLower || "spa" in nameLower || "jacuzzi" in nameLower || "hot tub" in nameLower || "fuente" in nameLower ->
                "Instalación de circuito eléctrico dedicado con protección GFCI obligatoria para equipos de piscina, spa o áreas húmedas según NEC Art. 680. Este servicio protege a los usuarios contra descargas eléctricas en entornos con agua y garantiza operación continua del motor o calentador. Incluye canalización resistente a la intemperie, desconectador accesible, unión equipotencial aplicable y prueba de disparo GFCI."

            "estufa" in nameLower || "secadora" in nameLower || "calentador" in nameLower || "tankless" in nameLower || "electrodoméstico" in nameLower || "triturador" in nameLower || "refrigerador" in nameLower ->
                "Instalación de circuito eléctrico dedicado desde el panel principal para electrodoméstico de alto consumo. Este servicio evita disparos frecuentes del breaker y sobrecargas en circuitos compartidos, cumpliendo con los requisitos de amperaje del fabricante. Incluye tendido de conductor de calibre adecuado, breaker correspondiente, receptáculo o caja de conexión reglamentaria y prueba de voltaje."

            "gfci" in nameLower || "afci" in nameLower || "receptáculo" in nameLower || "tomacorriente" in nameLower ->
                "Instalación o actualización de receptáculo eléctrico listado UL con protección y acabado profesional. Este servicio mejora la seguridad contra descargas eléctricas en cocinas, baños, exteriores o áreas de trabajo y asegura una sujeción firme sin falsos contactos. Incluye verificación de polaridad y tierra física, conexión segura, prueba de disparo y reinicio (en dispositivos GFCI/AFCI) y placa de acabado nivelada."

            "interruptor" in nameLower || "dimmer" in nameLower || "3 vías" in nameLower || "3-way" in nameLower || "4-way" in nameLower || "sensor" in nameLower || "temporizador" in nameLower || "fotocelda" in nameLower || "timbre" in nameLower ->
                "Instalación o reemplazo de dispositivo de control eléctrico (interruptor, dimmer, sensor o temporizador) compatible con el tipo de carga instalada. Este servicio aporta comodidad, control preciso de la iluminación y ahorro energético sin parpadeos ni ruidos eléctricos. Incluye revisión de conductores y neutro en caja, montaje nivelado, configuración básica y prueba operativa completa."

            "ventilador" in nameLower || "extractor" in nameLower ->
                "Instalación o reemplazo de ventilador de techo o extractor con fijación estructural segura. Este servicio mejora la circulación de aire y extracción de humedad operando de forma silenciosa y libre de vibraciones. Incluye verificación o instalación de caja eléctrica apta para soporte de carga, empalmes con conectores listados, conexión de controles/luz y prueba en todas las velocidades."

            "luminaria" in nameLower || "luz" in nameLower || "luces" in nameLower || "led" in nameLower || "candelabro" in nameLower || "lámpara" in nameLower || "reflector" in nameLower || "espejo" in nameLower || "paisaje" in nameLower ->
                "Instalación de sistema de iluminación LED o luminaria decorativa/exterior con terminaciones limpias y alineadas. Este servicio realza la estética, visibilidad y eficiencia energética del espacio con materiales certificados. Incluye verificación de soporte en caja eléctrica, cortes limpios (si aplica), conexiones seguras con conectores listados y prueba de encendido sin parpadeos."

            "remodelada" in nameLower || "ampliación" in nameLower || "habitación nueva" in nameLower || "rewire" in nameLower ->
                "Ejecución integral del sistema eléctrico (rough-in y acabado/trim) para remodelación, ampliación o recableado residencial conforme al NEC vigente. Este servicio moderniza por completo la distribución eléctrica del área, eliminando cableado envejecido y garantizando circuitos dedicados suficientes para las necesidades actuales. Incluye tendido de circuitos nuevos, cajas eléctricas, protecciones AFCI/GFCI, instalación de dispositivos finales y pruebas completas de seguridad."

            "conduit" in nameLower || "emt" in nameLower || "pvc" in nameLower || "alambrado" in nameLower || "cable" in nameLower || "zanja" in nameLower || "canaleta" in nameLower ->
                "Instalación o reparación de canalización y cableado eléctrico protegido conforme al factor de llenado y normativas del NEC. Este servicio resguarda los conductores contra daños físicos, humedad y exposición solar, garantizando una instalación ordenada y duradera. Incluye tendido de tubería/cable, soportes y abrazaderas a intervalos reglamentarios, sellado de entradas y pruebas de continuidad."

            "diagnóstico" in nameLower || "falla" in nameLower || "cortocircuito" in nameLower || "inspección" in nameLower || "térmica" in nameLower || "emergencia" in nameLower || "mantenimiento" in nameLower ->
                "Servicio técnico especializado de diagnóstico, inspección o mantenimiento preventivo eléctrico. Este servicio permite localizar con precisión la causa raíz de fallas, puntos calientes, caídas de voltaje o circuitos sobrecargados antes de que provoquen daños mayores. Incluye mediciones con instrumentos calibrados, revisión de conexiones y terminales, reporte claro de hallazgos y recomendaciones correctivas."

            "reubicación" in nameLower ->
                "Servicio profesional de reubicación de punto eléctrico, caja o canalización a la nueva posición solicitada. Este servicio adapta la instalación existente a cambios de diseño o mobiliario manteniendo la accesibilidad y seguridad exigidas por el código. Incluye desconexión segura, adecuación o extensión de conductores en caja accesible y prueba final de operación."

            else ->
                "Ejecución profesional del servicio eléctrico solicitado utilizando materiales listados UL y buenas prácticas de instalación. Este servicio garantiza un funcionamiento seguro, confiable y conforme al Código Eléctrico Nacional (NEC). Incluye preparación del área, montaje y conexiones seguras, limpieza básica del punto de trabajo y pruebas finales de voltaje y continuidad."
        }

        val specEn = when {
            "400a" in nameLower || "heavy-up" in nameLower ->
                "Comprehensive 400A main electrical service upgrade (dual-panel distribution system). This service provides maximum electrical capacity for large residences, future expansions, multiple HVAC systems, pools, and EV chargers without overload risk. Includes service entrance upgrade, new panel enclosures, circuit transfer and clear labeling, new code-compliant breakers, and grounding/bonding system upgrade."

            "federal pacific" in nameLower || "zinsco" in nameLower || "antiguo" in nameLower || "obsolete" in nameLower ->
                "Complete replacement of obsolete electrical panel with a modern, UL-listed load center. This service eliminates overheating hazards and breaker-trip failures common in legacy panels, restoring home safety and meeting insurance requirements. Includes safe removal of the old enclosure, new panel mounting, listed breakers, full circuit transfer and labeling, and grounding verification."

            "200a" in nameLower || "panel eléctrico principal" in nameLower || "100 amperios" in nameLower || "150 amperios" in nameLower ->
                "Replacement of the existing electrical panel with a new load center offering expanded distribution capacity (e.g., 40/42 spaces/circuits based on rating). This service eliminates panel overcrowding, safely separates overloaded circuits, and provides spare capacity for future expansions (remodels, EV chargers, pools, or new equipment). Includes old panel removal, new enclosure installation, transfer and clear labeling of all existing circuits, new code-compliant breakers, and grounding verification."

            "subpanel" in nameLower ->
                "Installation or replacement of a secondary distribution subpanel with dedicated feeder. This service relieves main panel congestion and brings circuit protection closer to garages, additions, kitchens, or workshops for easier future expansion. Includes enclosure mounting, strict neutral/ground bus separation per NEC, required breakers, full circuit labeling, and voltage/load testing."

            "generador" in nameLower || "transfer switch" in nameLower || "interlock" in nameLower ->
                "Installation of a safe backup power transfer system (Transfer Switch / Interlock Kit) and exterior power inlet box. This service allows you to power essential home circuits during outages safely while preventing dangerous utility backfeed. Includes weatherproof inlet mounting, code-compliant mechanical interlock/transfer wiring, labeling, and operational transfer testing."

            "sobretensiones" in nameLower || "surge" in nameLower ->
                "Installation of a UL-listed Surge Protective Device (SPD) for protection against voltage spikes and transient surges. This service safeguards sensitive appliances, HVAC control boards, and home electronics from utility grid fluctuations. Includes short-lead mounting for optimal clamping performance, dedicated breaker connection, and protection status verification."

            "puesta a tierra" in nameLower || "ground" in nameLower || "varilla" in nameLower || "bonding" in nameLower ->
                "Upgrade or installation of the grounding electrode and equipotential bonding system. This service establishes a safe fault-current path during electrical faults or lightning events, stabilizing system voltage and protecting people and equipment. Includes driving code-compliant ground rods, listed clamps, continuous copper grounding conductor to the panel, and continuity verification."

            "breaker" in nameLower || "interruptor principal" in nameLower ->
                "Replacement or installation of a new, panel-compatible circuit breaker. This service restores reliable overcurrent, short-circuit, or arc/ground-fault protection (AFCI/GFCI as applicable), preventing nuisance trips and overheating. Includes bus bar inspection, manufacturer-calibrated torque, circuit labeling, and operational testing."

            isEv ->
                "Installation of a dedicated Level 2 EV charger circuit sized for 125% continuous load per NEC Art. 625. This service delivers fast, reliable, and safe home charging without overloading your existing electrical system. Includes properly sized copper conductors, required breaker/protection, industrial-grade NEMA 14-50 receptacle or hardwire connection, secure mounting, and full voltage/load testing."

            "mini-split" in nameLower || "a/c" in nameLower || "hvac" in nameLower || "condensadora" in nameLower || "desconect" in nameLower || "manejadora" in nameLower || "heat pump" in nameLower ->
                "Dedicated electrical power supply installation for HVAC / A/C / Mini-Split equipment sized per nameplate ratings (MCA/MOP). This service ensures reliable compressor startup and operation while protecting against voltage drop and overloads. Includes sight-line disconnect box, listed liquidtight whip and fittings, dedicated breaker, and final voltage verification."

            "piscina" in nameLower || "spa" in nameLower || "jacuzzi" in nameLower || "hot tub" in nameLower || "fuente" in nameLower ->
                "Installation of a dedicated GFCI-protected electrical circuit for pool, spa, or wet-location equipment per NEC Art. 680. This service protects users from shock hazards around water and ensures dependable pump or heater performance. Includes weatherproof raceway, accessible disconnect, applicable equipotential bonding, and GFCI trip testing."

            "estufa" in nameLower || "secadora" in nameLower || "calentador" in nameLower || "tankless" in nameLower || "electrodoméstico" in nameLower || "triturador" in nameLower || "refrigerador" in nameLower ->
                "Installation of a dedicated branch circuit from the main panel for a high-demand appliance. This service eliminates nuisance breaker trips and shared-circuit overloads while meeting manufacturer amperage requirements. Includes properly sized conductors, matching breaker, code-compliant receptacle or junction box, and voltage testing."

            "gfci" in nameLower || "afci" in nameLower || "receptáculo" in nameLower || "tomacorriente" in nameLower ->
                "Installation or upgrade of a UL-listed electrical receptacle with clean, professional finish. This service enhances shock protection in kitchens, baths, exteriors, or work areas and ensures tight, reliable plug retention. Includes polarity and ground check, secure terminations, GFCI/AFCI trip/reset testing (where applicable), and flush wall plate alignment."

            "interruptor" in nameLower || "dimmer" in nameLower || "3 vías" in nameLower || "3-way" in nameLower || "4-way" in nameLower || "sensor" in nameLower || "temporizador" in nameLower || "fotocelda" in nameLower || "timbre" in nameLower ->
                "Installation or replacement of an electrical control device (switch, dimmer, sensor, or timer) matched to the connected load. This service improves convenience, lighting control, and energy efficiency without flicker or buzzing. Includes conductor and neutral verification, level mounting, basic setup, and full operational testing."

            "ventilador" in nameLower || "extractor" in nameLower ->
                "Installation or replacement of a ceiling fan or exhaust fan with proper structural support. This service improves air circulation and moisture removal with quiet, vibration-free performance. Includes verification or installation of a load-rated electrical box, UL-listed wire terminations, switch/light connection, and multi-speed testing."

            "luminaria" in nameLower || "luz" in nameLower || "luces" in nameLower || "led" in nameLower || "candelabro" in nameLower || "lámpara" in nameLower || "reflector" in nameLower || "espejo" in nameLower || "paisaje" in nameLower ->
                "Installation of LED lighting or decorative/exterior fixtures with clean, aligned finishes. This service upgrades visibility, aesthetics, and energy efficiency using certified components. Includes box support verification, clean cutouts (as needed), listed wire terminations, and flicker-free operational testing."

            "remodelada" in nameLower || "ampliación" in nameLower || "habitación nueva" in nameLower || "rewire" in nameLower ->
                "Complete electrical rough-in and trim-out for residential remodel, addition, or rewire per current NEC standards. This service modernizes power distribution, eliminates aging wiring, and provides dedicated circuits for today's electrical demands. Includes new branch circuits, boxes, AFCI/GFCI protection, finish devices, and full safety testing."

            "conduit" in nameLower || "emt" in nameLower || "pvc" in nameLower || "alambrado" in nameLower || "cable" in nameLower || "zanja" in nameLower || "canaleta" in nameLower ->
                "Installation or repair of protected electrical raceway and wiring per NEC fill and installation standards. This service shields conductors from physical damage, moisture, and UV exposure for a clean, long-lasting installation. Includes conduit/cable routing, code-spaced straps and supports, entry sealing, and continuity testing."

            "diagnóstico" in nameLower || "falla" in nameLower || "cortocircuito" in nameLower || "inspección" in nameLower || "térmica" in nameLower || "emergencia" in nameLower || "mantenimiento" in nameLower ->
                "Specialized electrical troubleshooting, inspection, or preventative maintenance service. This service accurately isolates root causes of faults, hot spots, voltage drop, or overloaded circuits before they cause costly damage. Includes calibrated meter testing, terminal and connection checks, a clear summary of findings, and corrective recommendations."

            "reubicación" in nameLower ->
                "Professional relocation of an electrical outlet, box, or raceway to the requested position. This service adapts existing wiring to layout or furniture changes while preserving code-required accessibility and safety. Includes safe de-energization, conductor adjustment via accessible junction box, and final operational testing."

            else ->
                "Professional execution of the requested electrical service using UL-listed materials and NEC-compliant installation practices. This service ensures safe, dependable operation and clean workmanship. Includes work-area preparation, secure mounting and terminations, basic cleanup, and final voltage and continuity testing."
        }

        val ctxNoteEs = if (extraContext.isNotBlank()) " Detalle adicional: ${extraContext.trim()}." else ""
        val ctxNoteEn = if (extraContext.isNotBlank()) " Additional detail: ${extraContext.trim()}." else ""

        val es = "• $qtyPrefix${item.nameEs}:\n  $specEs$ctxNoteEs"
        val en = "• $qtyPrefix${item.nameEn}:\n  $specEn$ctxNoteEn"
        return es to en
    }

    fun enhanceScopeOfWork(
        selectedServices: List<Pair<ServiceItem, Int>>,
        roughNotesEs: String,
        roughNotesEn: String = ""
    ): Pair<String, String> {
        val itemLinesEs = selectedServices.map { (item, qty) ->
            buildDetailedLineItemDescription(item, qty).first
        }
        val itemLinesEn = selectedServices.map { (item, qty) ->
            buildDetailedLineItemDescription(item, qty).second
        }

        val assistedIntroEs = if (roughNotesEs.isNotBlank()) {
            "Alcance asistido basado en notas de campo y servicios seleccionados:\n${roughNotesEs.trim()}"
        } else {
            "Alcance técnico detallado de los servicios eléctricos seleccionados:"
        }

        val assistedIntroEn = if (roughNotesEn.isNotBlank()) {
            "Assisted scope based on field notes and selected services:\n${roughNotesEn.trim()}"
        } else {
            "Detailed technical scope for the selected electrical services:"
        }

        val fullEs = buildString {
            appendLine(assistedIntroEs)
            if (itemLinesEs.isNotEmpty()) {
                appendLine()
                appendLine("Detalle técnico por servicio:")
                itemLinesEs.forEach {
                    appendLine(it)
                    appendLine()
                }
            }
            appendLine("Condiciones y cumplimiento: Todos los trabajos se realizan conforme al Código Eléctrico Nacional (NEC) y normativas locales aplicables. Trabajos ocultos o modificaciones fuera del alcance listado se cotizan por separado con aprobación previa.")
        }.trim()

        val fullEn = buildString {
            appendLine(assistedIntroEn)
            if (itemLinesEn.isNotEmpty()) {
                appendLine()
                appendLine("Service-by-service technical breakdown:")
                itemLinesEn.forEach {
                    appendLine(it)
                    appendLine()
                }
            }
            appendLine("Compliance & terms: All work is performed in accordance with the National Electrical Code (NEC) and applicable local codes. Concealed conditions or changes outside the listed scope require prior written approval.")
        }.trim()

        return fullEs to fullEn
    }
}
