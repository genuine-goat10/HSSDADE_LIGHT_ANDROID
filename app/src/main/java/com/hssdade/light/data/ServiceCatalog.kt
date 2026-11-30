package com.hssdade.light.data

data class ServiceItem(
    val id: Int,
    val category: String,
    val nameEs: String,
    val nameEn: String,
    val hours: Double,
    val materials: Double
)

object ServiceCatalog {
    val all: List<ServiceItem> = listOf(
        // Receptáculos e interruptores
        ServiceItem(1, "Receptáculos e interruptores", "Instalación de tomacorriente estándar 15A/20A", "Standard 15A/20A duplex outlet installation", 1.0, 18.0),
        ServiceItem(2, "Receptáculos e interruptores", "Instalación de tomacorriente GFCI (cocina/baño/exterior)", "GFCI outlet installation (kitchen/bath/exterior)", 1.25, 34.0),
        ServiceItem(3, "Receptáculos e interruptores", "Reemplazo de tomacorriente dañado o flojo", "Damaged or loose outlet replacement", 0.75, 14.0),
        ServiceItem(4, "Receptáculos e interruptores", "Instalación de interruptor sencillo / dimmer LED", "Single-pole switch / LED dimmer installation", 1.0, 28.0),
        ServiceItem(5, "Receptáculos e interruptores", "Instalación de interruptores 3-way / 4-way", "3-way / 4-way switch installation", 1.5, 36.0),

        // Iluminación y ventilación
        ServiceItem(10, "Iluminación y ventilación", "Instalación de luz empotrada LED (Recessed / High Hat)", "Recessed LED light (High Hat) installation", 1.25, 35.0),
        ServiceItem(11, "Iluminación y ventilación", "Instalación de lámpara colgante o chandelier", "Pendant light or chandelier installation", 1.75, 25.0),
        ServiceItem(12, "Iluminación y ventilación", "Instalación de ventilador de techo con soporte", "Ceiling fan installation with fan-rated box", 2.0, 42.0),
        ServiceItem(13, "Iluminación y ventilación", "Instalación de luz exterior de seguridad / fotocelda", "Exterior security / photocell floodlight installation", 1.5, 48.0),

        // Circuitos nuevos y servicios generales
        ServiceItem(20, "Circuitos nuevos", "Circuito dedicado 120V 20A (microondas/nevera/lavadora)", "Dedicated 120V 20A circuit (microwave/fridge/washer)", 2.5, 65.0),
        ServiceItem(21, "Circuitos nuevos", "Circuito dedicado 240V 30A-50A (secadora/estufa/horno)", "Dedicated 240V 30A-50A circuit (dryer/range/oven)", 3.5, 125.0),
        ServiceItem(22, "Circuitos nuevos", "Circuito y desconectador para Mini-Split / A/C", "Mini-Split / A/C dedicated circuit & disconnect", 3.0, 115.0),
        ServiceItem(23, "Circuitos nuevos", "Instalación de cargador EV Nivel 2 (NEMA 14-50 / Hardwire)", "Level 2 EV charger installation (NEMA 14-50 / Hardwire)", 4.0, 165.0),
        ServiceItem(24, "Circuitos nuevos", "Alambrado", "Wiring", 3.0, 95.0),
        ServiceItem(25, "Circuitos nuevos", "Reubicación", "Relocation", 2.5, 65.0),

        // Paneles, protección y diagnóstico
        ServiceItem(30, "Paneles, protección y diagnóstico", "Reemplazo de breaker estándar / GFCI / AFCI", "Standard / GFCI / AFCI breaker replacement", 1.0, 58.0),
        ServiceItem(31, "Paneles, protección y diagnóstico", "Instalación de supresor de sobretensiones (Whole-Home Surge)", "Whole-home surge protector installation", 1.5, 135.0),
        ServiceItem(32, "Paneles, protección y diagnóstico", "Instalación de subpanel eléctrico 60A–125A", "60A–125A electrical subpanel installation", 5.5, 290.0),
        ServiceItem(33, "Paneles, protección y diagnóstico", "Actualización de panel principal 150A / 200A", "150A / 200A main electrical panel upgrade", 8.0, 620.0),
        ServiceItem(34, "Paneles, protección y diagnóstico", "Diagnóstico eléctrico y localización de falla (Troubleshooting)", "Electrical troubleshooting & fault diagnosis", 1.5, 15.0)
    )
}
