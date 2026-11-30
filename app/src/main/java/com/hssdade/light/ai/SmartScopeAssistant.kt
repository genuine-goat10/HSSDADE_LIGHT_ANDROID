package com.hssdade.light.ai

import com.hssdade.light.data.ServiceItem

object SmartScopeAssistant {

    fun buildDetailedLineItemDescription(
        item: ServiceItem,
        quantity: Int = 1,
        extraContext: String = ""
    ): Pair<String, String> {
        val qtyPrefixEs = if (quantity > 1) "(x$quantity) " else ""
        val qtyPrefixEn = if (quantity > 1) "(x$quantity) " else ""
        val nameLower = "${item.nameEs} ${item.nameEn}".lowercase()

        val specEs = when {
            "panel" in nameLower || "tablero" in nameLower || "subpanel" in nameLower || "breaker" in nameLower ->
                "Incluye verificación de bus/barras, torque calibrado según fabricante y etiquetado claro de circuitos; cumple requisitos NEC de espacio de trabajo, protección AFCI/GFCI y puesta a tierra/unión (grounding & bonding)."
            "ev" in nameLower || "cargador" in nameLower || "nema 14-50" in nameLower ->
                "Incluye cálculo de carga continua al 125% (NEC Art. 625), conductor de calibre adecuado, desconectador/protección requerida, fijación segura y prueba de voltaje y continuidad bajo carga."
            "mini-split" in nameLower || "a/c" in nameLower || "hvac" in nameLower || "condensadora" in nameLower || "desconect" in nameLower ->
                "Incluye caja desconectadora dentro de línea de vista, liquidtight flexible whip con conectores listados, protección contra sobrecorriente según placa del equipo (MCA/MOP) y verificación de voltaje."
            "gfci" in nameLower || "afci" in nameLower || "receptáculo" in nameLower || "tomacorriente" in nameLower ->
                "Incluye dispositivo listado UL/NEC, revisión de polaridad, conexión firme a tierra, prueba de disparo y reinicio (trip/reset) y placa de acabado nivelada."
            "interruptor" in nameLower || "dimmer" in nameLower || "3 vías" in nameLower || "3-way" in nameLower || "sensor" in nameLower || "temporizador" in nameLower ->
                "Incluye conexión de conductores, verificación de carga/compatibilidad (LED/ventilador/motor), sujeción en caja eléctrica y prueba operativa de encendido, apagado y control."
            "ventilador" in nameLower || "extractor" in nameLower || "luminaria" in nameLower || "luz" in nameLower || "led" in nameLower || "candelabro" in nameLower ->
                "Incluye verificación o instalación de caja y soporte estructural apto para el peso/carga del equipo, empalmes seguros con conectores listados y prueba de funcionamiento sin parpadeo ni vibración."
            "conduit" in nameLower || "emt" in nameLower || "pvc" in nameLower || "alambrado" in nameLower || "cable" in nameLower || "zanja" in nameLower ->
                "Incluye tendido de canalización y conductores según factor de llenado (NEC Cap. 9) y temperatura de terminales, soportes a intervalos reglamentarios y pruebas de continuidad y aislamiento."
            "diagnóstico" in nameLower || "falla" in nameLower || "cortocircuito" in nameLower || "inspección" in nameLower || "térmica" in nameLower ->
                "Incluye medición de voltaje, corriente, caída de tensión y continuidad, localización de causa raíz y reporte técnico de hallazgos y acciones correctivas recomendadas."
            "reubicación" in nameLower ->
                "Incluye desconexión segura, reubicación del punto/caja/canalización a la posición solicitada, extensión o adecuación de conductores y verificación final de operación."
            else ->
                "Incluye suministro de materiales listados UL aplicables, conexión segura, cumplimiento con el Código Eléctrico Nacional (NEC) y pruebas finales de voltaje, continuidad y seguridad."
        }

        val specEn = when {
            "panel" in nameLower || "tablero" in nameLower || "subpanel" in nameLower || "breaker" in nameLower ->
                "Includes bus/lug inspection, manufacturer-specified torque, and clear circuit labeling; complies with NEC working space, AFCI/GFCI protection, and grounding/bonding rules."
            "ev" in nameLower || "cargador" in nameLower || "nema 14-50" in nameLower ->
                "Includes 125% continuous load calculation (NEC Art. 625), properly sized conductors, required disconnect/overcurrent protection, secure mounting, and full voltage/load testing."
            "mini-split" in nameLower || "a/c" in nameLower || "hvac" in nameLower || "condensadora" in nameLower || "desconect" in nameLower ->
                "Includes sight-line disconnect box, listed liquidtight whip with fittings, overcurrent protection per equipment nameplate (MCA/MOP), and voltage verification."
            "gfci" in nameLower || "afci" in nameLower || "receptáculo" in nameLower || "tomacorriente" in nameLower ->
                "Includes UL/NEC-listed device, polarity check, solid equipment ground connection, trip/reset test, and flush trim plate installation."
            "interruptor" in nameLower || "dimmer" in nameLower || "3 vías" in nameLower || "3-way" in nameLower || "sensor" in nameLower || "temporizador" in nameLower ->
                "Includes conductor termination, load/dimmer/fan compatibility check, box mounting, and operational testing of switching and dimming/control functions."
            "ventilador" in nameLower || "extractor" in nameLower || "luminaria" in nameLower || "luz" in nameLower || "led" in nameLower || "candelabro" in nameLower ->
                "Includes verification or installation of load/weight-rated box and structural support, listed terminations, and operational check for flicker-free, vibration-free performance."
            "conduit" in nameLower || "emt" in nameLower || "pvc" in nameLower || "alambrado" in nameLower || "cable" in nameLower || "zanja" in nameLower ->
                "Includes raceway and conductor installation per NEC Chapter 9 fill and terminal temperature ratings, code-spaced supports, and continuity/safety verification."
            "diagnóstico" in nameLower || "falla" in nameLower || "cortocircuito" in nameLower || "inspección" in nameLower || "térmica" in nameLower ->
                "Includes voltage, amperage, voltage-drop, and continuity testing, root-cause isolation, and a clear technical summary of findings and recommended corrective work."
            "reubicación" in nameLower ->
                "Includes safe de-energization and disconnection, relocation of device/box/conduit to the new spot, conductor adjustment, and final operational testing."
            else ->
                "Includes applicable UL-listed materials, secure terminations, National Electrical Code (NEC) compliance, and final voltage, continuity, and safety checks."
        }

        val ctxNoteEs = if (extraContext.isNotBlank()) " Detalle adicional: ${extraContext.trim()}." else ""
        val ctxNoteEn = if (extraContext.isNotBlank()) " Additional detail: ${extraContext.trim()}." else ""

        val es = "• $qtyPrefixEs${item.nameEs}: $specEs$ctxNoteEs"
        val en = "• $qtyPrefixEn${item.nameEn}: $specEn$ctxNoteEn"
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
            "Alcance técnico detallado de los servicios eléctricos seleccionados (estimado: ${selectedServices.sumOf { it.first.hours * it.second }} hrs de equipo):"
        }

        val assistedIntroEn = if (roughNotesEn.isNotBlank() || roughNotesEs.isNotBlank()) {
            val baseNote = if (roughNotesEn.isNotBlank()) roughNotesEn.trim() else roughNotesEs.trim()
            "Assisted scope based on field notes and selected services:\n$baseNote"
        } else {
            "Detailed technical scope for selected electrical services (estimated crew time: ${selectedServices.sumOf { it.first.hours * it.second }} hrs):"
        }

        val fullEs = buildString {
            appendLine(assistedIntroEs)
            if (itemLinesEs.isNotEmpty()) {
                appendLine()
                appendLine("Detalle técnico por servicio:")
                itemLinesEs.forEach { appendLine(it) }
            }
            appendLine()
            appendLine("Condiciones y cumplimiento: Todos los trabajos se realizan conforme al Código Eléctrico Nacional (NEC) y normativas locales aplicables. Trabajos ocultos o modificaciones fuera del alcance listado se cotizan por separado con aprobación previa.")
        }.trim()

        val fullEn = buildString {
            appendLine(assistedIntroEn)
            if (itemLinesEn.isNotEmpty()) {
                appendLine()
                appendLine("Service-by-service technical breakdown:")
                itemLinesEn.forEach { appendLine(it) }
            }
            appendLine()
            appendLine("Compliance & terms: All work is performed in accordance with the National Electrical Code (NEC) and applicable local codes. Concealed conditions or changes outside the listed scope require prior written approval.")
        }.trim()

        return fullEs to fullEn
    }
}
