package com.footballvision.ai.model

enum class FootChoice(val label: String) {
    LEFT("Left Foot"),
    RIGHT("Right Foot"),
    BOTH("Both Feet")
}

enum class FootballSkill(val label: String, val focusSummary: String) {
    PASSING("Passing", "Plant foot direction, weight transfer & clean release"),
    DRIBBLING("Dribbling", "Close touches, knee bend & low centre of gravity"),
    SHOOTING("Shooting", "Approach angle, strike zone contact & follow-through"),
    FREE_KICKS("Free Kicks", "Curvature/dip intent, shoulder tilt & hip whip")
}

enum class SpinFlightType(val label: String, val shortHint: String) {
    FLAT("Flat", "Direct, driven line with minimal lateral bend"),
    TOP_SPIN("Top Spin", "Rises then dips sharply toward target"),
    SIDE_SPIN("Side Spin", "Curves horizontally around wall or defender"),
    KNUCKLE("Knuckle", "Low-spin flutter with unpredictable late movement"),
    LOFTED("Lofted / Chip", "High arc over pressure or goalkeeper")
}

enum class BootContactZone(val label: String) {
    INSIDE_ARCH("Inside Arch"),
    INSIDE_INSTEP_RIDGE("Inside-Instep Ridge (Curl)"),
    INSTEP_LACES("Instep / Laces"),
    OUTSIDE_BOOT("Outside Boot"),
    TOE_SOLE("Toe / Sole Control")
}

enum class BallStrikeQuadrant(
    val label: String,
    val xNorm: Float,
    val yNorm: Float
) {
    LOW_CENTRE("Low & Central", 0f, 0.55f),
    CENTRE("Dead Centre", 0f, 0f),
    LOW_INSIDE("Low & Inside", -0.45f, 0.5f),
    LOW_OUTSIDE_CURL("Low & Curl Side", 0.55f, 0.45f),
    UNDER_BALL("Underneath Panel", 0f, 0.8f)
}

data class StrikeBlueprint(
    val bootZone: BootContactZone,
    val ballQuadrant: BallStrikeQuadrant,
    val coachingCue: String,
    val keyCheckpoints: List<String>
)

data class DrillConfig(
    val foot: FootChoice = FootChoice.RIGHT,
    val skill: FootballSkill = FootballSkill.PASSING,
    val spinType: SpinFlightType = SpinFlightType.FLAT
) {
    fun blueprint(): StrikeBlueprint = when (skill) {
        FootballSkill.PASSING -> when (spinType) {
            SpinFlightType.SIDE_SPIN -> StrikeBlueprint(
                bootZone = BootContactZone.INSIDE_INSTEP_RIDGE,
                ballQuadrant = BallStrikeQuadrant.LOW_OUTSIDE_CURL,
                coachingCue = "Strike slightly low on the curl side with a locked inside-instep to bend around pressure.",
                keyCheckpoints = listOf("Plant foot beside ball", "Ankle locked", "Clean hip turn")
            )
            SpinFlightType.LOFTED -> StrikeBlueprint(
                bootZone = BootContactZone.INSIDE_ARCH,
                ballQuadrant = BallStrikeQuadrant.UNDER_BALL,
                coachingCue = "Catch slightly underneath with a smooth upward sweep and slight lean back.",
                keyCheckpoints = listOf("Knee soft", "Lift through contact", "Balanced landing")
            )
            else -> StrikeBlueprint(
                bootZone = BootContactZone.INSIDE_ARCH,
                ballQuadrant = BallStrikeQuadrant.LOW_CENTRE,
                coachingCue = "Hit low and central with the inside arch, toe slightly up, and plant foot pointing at target.",
                keyCheckpoints = listOf("Plant foot aimed at target", "Ankle firm", "Head steady")
            )
        }

        FootballSkill.DRIBBLING -> StrikeBlueprint(
            bootZone = BootContactZone.TOE_SOLE,
            ballQuadrant = BallStrikeQuadrant.CENTRE,
            coachingCue = "Keep light, frequent touches near the centre of the ball with knees bent and eyes up.",
            keyCheckpoints = listOf("33-point posture low", "Ball stays within 1 step", "Quick foot recovery")
        )

        FootballSkill.SHOOTING, FootballSkill.FREE_KICKS -> when (spinType) {
            SpinFlightType.SIDE_SPIN -> StrikeBlueprint(
                bootZone = BootContactZone.INSIDE_INSTEP_RIDGE,
                ballQuadrant = BallStrikeQuadrant.LOW_OUTSIDE_CURL,
                coachingCue = "Angle your approach, plant wide enough for room, and whip across the lower curl zone.",
                keyCheckpoints = listOf("Plant foot angle", "Lateral torso lean", "Follow-through across body")
            )
            SpinFlightType.TOP_SPIN -> StrikeBlueprint(
                bootZone = BootContactZone.INSTEP_LACES,
                ballQuadrant = BallStrikeQuadrant.CENTRE,
                coachingCue = "Drive through the laces with chest over the ball so top spin pulls the shot down.",
                keyCheckpoints = listOf("Chest over ball", "Pointed toes down", "Strong hip drive")
            )
            SpinFlightType.KNUCKLE -> StrikeBlueprint(
                bootZone = BootContactZone.INSTEP_LACES,
                ballQuadrant = BallStrikeQuadrant.CENTRE,
                coachingCue = "Strike cleanly through the centre with a rigid ankle and minimal follow-through twist.",
                keyCheckpoints = listOf("Zero ankle roll", "Firm lock at impact", "Short follow-through")
            )
            SpinFlightType.LOFTED -> StrikeBlueprint(
                bootZone = BootContactZone.INSIDE_ARCH,
                ballQuadrant = BallStrikeQuadrant.UNDER_BALL,
                coachingCue = "Clip under the ball smoothly to clear the wall or keeper without over-hitting.",
                keyCheckpoints = listOf("Controlled backswing", "Smooth lift", "Balanced finish")
            )
            SpinFlightType.FLAT -> StrikeBlueprint(
                bootZone = BootContactZone.INSTEP_LACES,
                ballQuadrant = BallStrikeQuadrant.LOW_CENTRE,
                coachingCue = "Strike low and central on the laces, keeping shoulders level to drive a flat line.",
                keyCheckpoints = listOf("Plant foot next to ball", "Torso steady", "Full follow-through")
            )
        }
    }
}

data class BallCalibrationState(
    val isLocked: Boolean = false,
    val progress: Float = 0f,
    val referenceRadiusPx: Float = 0f,
    val statusText: String = "Hold the football inside the ring to lock tracking"
)

data class RepAnalysisSummary(
    val intendedSummary: String,
    val detectedSummary: String,
    val oneFixCue: String,
    val detectedBallQuadrant: BallStrikeQuadrant,
    val detectedBootZone: BootContactZone,
    val trackedFrames: Int
)
