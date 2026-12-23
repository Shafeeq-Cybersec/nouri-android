package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.*
import kotlin.math.cos
import kotlin.math.sin

val additionalMoves = buildList {
    fun group(area: String, gear: String, variants: String) {
        variants.split('|').forEach { add(Movement(it, area, gear)) }
    }
    group(
        "Chest",
        "Bodyweight",
        "Wide push-up|Archer push-up|Pike push-up|Knee push-up|Wall push-up|Spiderman push-up|Hindu push-up|Clap push-up|Ring push-up|Ring dip|Deficit push-up|Staggered push-up|Hand release push-up|Pseudo planche push-up",
    )
    group(
        "Back",
        "Bodyweight",
        "Neutral grip pull-up|Commando pull-up|Negative pull-up|Scapular pull-up|Archer pull-up|Wide grip pull-up|Dead hang|Active hang|Ring row|Towel pull-up|Prone Y raise|Reverse snow angel|Swimmer",
    )
    group(
        "Shoulders",
        "Bodyweight",
        "Wall angel|Handstand hold|Wall walk|Handstand push-up|Shoulder tap|Arm circles|Scapular push-up|Bear crawl|Crab walk",
    )
    group(
        "Legs",
        "Bodyweight",
        "Pistol squat|Cossack squat|Lateral lunge|Curtsy lunge|Jump squat|Sumo squat|Box squat|Skater squat|Shrimp squat|Frog pump|Single leg glute bridge|Glute march|Donkey kick|Fire hydrant|Nordic curl|Reverse Nordic curl|Single leg calf raise|Tibialis raise|Jump lunge|Forward lunge|Squat pulse|Wall squat|Lateral step-up|Box jump|Broad jump|Depth jump|Speed skater|Skipping|Hip airplane|Lateral leg raise|Glute bridge walkout|Single leg box squat|Sissy squat",
    )
    group(
        "Core",
        "Bodyweight",
        "Hollow hold|Hollow rock|Russian twist|L-sit|V-up|Toe touch|Reverse crunch|Heel taps|Flutter kick|Scissor kick|Windshield wiper|Hanging leg raise|Dragon flag|Boat hold|Bear plank|High plank|Plank walkout|Plank jack|Plank hip dip|Side plank reach|Star plank|Knee tuck|Cross body mountain climber|Inchworm|Jackknife|Seated knee tuck|Toes to bar|Bird dog crunch|Forearm plank|Side crunch|Tuck hold",
    )
    group(
        "Cardio",
        "Bodyweight",
        "Sprint|Jogging|Trail running|Race walking|Marching|Butt kicks|Shadow boxing|Grapevine|Side shuffle|Bear shuffle|Jump rope|Double under|Stair running|Cross country skiing|Skating|Tennis|Badminton|Basketball|Football|Volleyball|Pickleball|Surfing|Kayaking|Climbing|Bouldering|Boxing|Kickboxing|Aerobics|Pilates|Yoga",
    )
    group(
        "Core",
        "Machine",
        "Cable crunch|Kneeling crunch|Standing cable crunch|Rotary torso|Captain’s chair knee raise|Back extension machine|Ab crunch machine",
    )
    group(
        "Legs",
        "Machine",
        "Lying leg curl|Seated leg curl|Standing leg curl|Seated calf raise|Standing calf raise|Hip adduction|Pendulum squat|Belt squat|Glute kickback|Smith machine squat|Smith machine lunge|Smith machine hip thrust|Single leg press|Horizontal leg press|Calf press",
    )
    group(
        "Arms",
        "Machine",
        "Assisted dip|Dip machine|Preacher curl machine|Triceps extension machine",
    )
    group(
        "Back",
        "Machine",
        "High row|Low row|T-bar row|Chest supported machine row|Reverse pec deck|Pullover machine|Close grip pulldown|Wide grip pulldown",
    )
    group(
        "Chest",
        "Machine",
        "Chest press|Incline chest press|Decline chest press|Pec deck|Smith machine bench press",
    )
    group(
        "Shoulders",
        "Machine",
        "Lateral raise machine|Shoulder press machine|Smith machine overhead press",
    )
    group(
        "Cardio",
        "Machine",
        "Air bike|Ski erg|Spin bike|Recumbent bike|Incline walking|Step machine|Indoor rowing|Indoor cycling",
    )
    group(
        "Full body",
        "Barbell",
        "Clean|Power clean|Hang clean|Snatch|Power snatch|Clean and jerk|Split jerk|Thruster|Hang power clean|Hang snatch|Muscle clean|Muscle snatch|High pull|Clean pull|Snatch pull|Overhead squat|Barbell complex",
    )
    group(
        "Back",
        "Barbell",
        "Rack pull|Deficit deadlift|Snatch grip deadlift|Block pull|Meadows row|Yates row|Seal row|Underhand barbell row|Landmine row|Barbell shrug",
    )
    group(
        "Legs",
        "Barbell",
        "Zercher squat|Low bar squat|High bar squat|Paused back squat|Paused front squat|Hack squat with barbell|Barbell split squat|Barbell lunge|Barbell step-up|Barbell calf raise|Barbell glute bridge|Good morning|Stiff leg deadlift|Box back squat|Barbell reverse lunge",
    )
    group(
        "Arms",
        "Barbell",
        "Reverse curl|Drag curl|EZ bar curl|Reverse wrist curl|EZ bar preacher curl|French press|JM press",
    )
    group(
        "Chest",
        "Barbell",
        "Paused bench press|Spoto press|Decline bench press|Barbell floor press|Wide grip bench press|Pin press",
    )
    group("Core", "Barbell", "Landmine rotation|Barbell rollout|Suitcase deadlift")
    group(
        "Full body",
        "Kettlebell",
        "Kettlebell clean|Kettlebell snatch|Kettlebell windmill|Kettlebell halo|Kettlebell figure eight|Single arm swing|Double kettlebell clean|Kettlebell thruster|Kettlebell high pull|Kettlebell deadlift|Kettlebell goblet squat|Kettlebell overhead carry|Kettlebell rack carry|Kettlebell suitcase carry|Kettlebell push press",
    )
    group(
        "Full body",
        "Medicine ball",
        "Wall ball|Ball slam|Rotational throw|Overhead throw|Chest pass|Medicine ball clean|Medicine ball squat|Medicine ball twist",
    )
    group("Core", "Bodyweight", "Standing oblique crunch|Tuck crunch|Plank saw|Seated leg lift")
    group(
        "Full body",
        "Other",
        "Sled push|Sled drag|Rope climb|Battle ropes|Sandbag carry|Sandbag clean|Tire flip|Trap bar deadlift|Yoke walk|Sledgehammer swing|Ab wheel rollout|Box step-over|Sled pull|Stability ball rollout|Stability ball pike",
    )
    group(
        "Mobility",
        "Bodyweight",
        "Cat cow|Child’s pose|Downward dog|Upward dog|Cobra|Hip flexor stretch|Pigeon pose|Half split|Forward fold|Seated twist|Thread the needle|Ankle rocks|Deep squat hold|Butterfly stretch|Standing quad stretch|Hamstring stretch|Calf stretch|Wrist circles|Shoulder rolls|Thoracic rotation|Hip circles|Open book|Couch stretch|Chest stretch|90/90 hip rotation",
    )
    for (tool in listOf("Dumbbell", "Cable", "Band")) {
        val equipment =
            when (tool) {
                "Band" -> "Resistance band"
                "Dumbbell" -> "Dumbbells"
                else -> tool
            }
        fun variants(area: String, names: String) {
            names.split('|').forEach { add(Movement("$tool $it", area, equipment)) }
        }
        variants(
            "Chest",
            "chest press|incline press|decline press|single arm press|chest fly|incline fly|decline fly|single arm fly",
        )
        variants(
            "Back",
            "row|bent over row|single arm row|pullover|reverse fly|shrug|high row|low row|rear delt row",
        )
        variants(
            "Legs",
            "squat|reverse lunge|split squat|step-up|lateral lunge|Romanian deadlift|deadlift|calf raise|hip thrust|glute bridge",
        )
        variants(
            "Shoulders",
            "front raise|lateral raise|overhead press|shoulder press|upright row|rear delt raise|single arm lateral raise|single arm shoulder press|external rotation",
        )
        variants(
            "Arms",
            "biceps curl|hammer curl|reverse curl|single arm curl|triceps extension|overhead triceps extension|triceps kickback|wrist curl|preacher curl|cross body curl",
        )
        variants("Core", "side bend|woodchop|standing rotation")
    }
    group(
        "Legs",
        "Resistance band",
        "Monster walk|Lateral band walk|Banded clamshell|Banded kickback|Banded leg curl|Banded hip abduction|Banded squat walk",
    )
    group(
        "Core",
        "Cable",
        "Pallof press|Pallof hold|Cable side crunch|Low to high woodchop|High to low woodchop",
    )
    group(
        "Back",
        "Cable",
        "Straight arm pulldown|Kneeling lat pulldown|Single arm pulldown|Cable face pull|Wide cable row",
    )
}

// Side-view kinematic sketches, drawn with fixed segment lengths and rotating joints.
private fun DrawScope.study(pose: String, phase: Float, tint: Color, bright: Color) {
    fun joint(a: Offset, length: Float, deg: Float): Offset {
        val r = Math.toRadians(deg.toDouble())
        return a + Offset(cos(r).toFloat(), sin(r).toFloat()) * length
    }
    fun limb(a: Offset, b: Offset, color: Color, w: Float) {
        drawLine(color.copy(alpha = .12f), a, b, w + 6, StrokeCap.Round)
        drawLine(color, a, b, w, StrokeCap.Round)
    }
    val floorPose = pose == "push" || pose == "bridge"
    val factor = minOf(size.width / 240f, size.height / (if (floorPose) 112f else 196f))
    withTransform({
        translate(
            size.width / 2 - 120 * factor,
            size.height / 2 - (if (floorPose) 146 else 98) * factor,
        )
        scale(factor, factor, Offset.Zero)
    }) {
        drawLine(
            bright.copy(alpha = .25f),
            Offset(40f, 180f),
            Offset(200f, 180f),
            2f,
            StrokeCap.Round,
        )
        // Solve the bend of a two-segment limb from its fixed endpoints.
        fun bend(a: Offset, b: Offset, length: Float, side: Float): Offset {
            val d = b - a
            val span = d.getDistance()
            val normal = Offset(-d.y, d.x) / span
            val height = kotlin.math.sqrt((length * length - span * span * .25f).coerceAtLeast(0f))
            return (a + b) * .5f + normal * height * side
        }
        fun torso(hip: Offset, shoulder: Offset, head: Offset) {
            limb(hip, shoulder, bright, 18f)
            limb(shoulder, head, bright, 7f)
            drawCircle(bright, 11f, head)
        }
        fun load(point: Offset) {
            drawCircle(tint, 10f, point)
            drawCircle(bright, 4f, point)
        }
        if (pose == "push") {
            val foot = Offset(45f, 176f)
            val ankle = Offset(39f, 164f)
            val shoulder = joint(ankle, 130f, -17 + 15 * phase)
            val hip = ankle + (shoulder - ankle) * .62f
            val palm = Offset(163f, 176f)
            val elbow = bend(shoulder, palm, 25f, 1f)
            limb(foot, ankle, bright, 7f)
            limb(ankle, hip, tint, 12f)
            torso(hip, shoulder, joint(shoulder, 23f, -6 + 15 * phase))
            limb(shoulder, elbow, tint, 10f)
            limb(elbow, palm, tint, 8f)
            limb(palm, palm + Offset(11f, 0f), bright, 6f)
            drawCircle(bright, 3.5f, elbow)
            return@withTransform
        }
        if (pose == "bridge") {
            val shoulder = Offset(69f, 168f)
            val foot = Offset(159f, 172f)
            val hip = joint(shoulder, 49f, -2 - 39 * phase)
            val knee = bend(hip, foot, 41f, -1f)
            limb(foot, foot + Offset(13f, 2f), bright, 8f)
            limb(foot, knee, bright, 10f)
            limb(knee, hip, tint, 14f)
            torso(hip, shoulder, Offset(44f, 168f))
            limb(shoulder, Offset(119f, 175f), tint, 8f)
            drawCircle(bright, 3.5f, knee)
            return@withTransform
        }
        if (pose == "hinge") {
            val ankle = Offset(112f, 171f)
            val knee = joint(ankle, 40f, -87 + 6 * phase)
            val hip = joint(knee, 41f, -94 - 37 * phase)
            val shoulder = joint(hip, 46f, -89 + 65 * phase)
            val hand = joint(shoulder, 52f, 82 + 2 * phase)
            limb(ankle, ankle + Offset(13f, 3f), bright, 8f)
            limb(ankle, knee, bright, 10f)
            limb(knee, hip, tint, 14f)
            torso(hip, shoulder, joint(shoulder, 22f, -76 + 57 * phase))
            limb(shoulder, hand, tint, 9f)
            load(hand)
            return@withTransform
        }
        val squat = if (pose == "squat") phase else 0f
        val heel = if (pose == "calf") phase else 0f
        val toe = Offset(127f, 175f)
        val ankle = joint(toe, 16f, 194 + 41 * heel)
        val knee = joint(ankle, 39f, -87 + 26 * squat)
        val hip = joint(knee, 40f, -93 - 86 * squat)
        val shoulder = joint(hip, 46f, -88 + 34 * squat)
        val head = joint(shoulder, 21f, -79 + 30 * squat)
        limb(ankle, toe, bright, 8f)
        limb(ankle, knee, bright, 10f)
        limb(hip, knee, tint, 14f)
        limb(hip, shoulder, bright, 19f)
        limb(shoulder, head, bright, 7f)
        drawCircle(bright, 11f, head)
        val arm =
            when (pose) {
                "squat" -> 5f
                "raise" -> 84 - 84 * phase
                "press" -> 10 - 91 * phase
                else -> 81f
            }
        val elbow = joint(shoulder, 25f, arm)
        val hand =
            joint(
                elbow,
                25f,
                when (pose) {
                    "curl" -> 74 - 142 * phase
                    "press" -> -87f
                    else -> arm - 4
                },
            )
        limb(shoulder, elbow, tint, 9f)
        limb(elbow, hand, tint, 8f)
        drawCircle(bright, 3.4f, elbow)
        if (pose !in listOf("squat", "calf")) {
            drawCircle(tint, 9f, hand)
            drawCircle(bright, 4f, hand)
        }
    }
}

@Composable
fun MovementStudy(title: String) {
    val move = title.lowercase()
    val pose =
        when {
            move in setOf("squat", "squat pulse", "sumo squat", "box squat") -> "squat"
            move in setOf("push-up", "diamond push-up", "wide push-up") -> "push"
            move in setOf("glute bridge", "barbell glute bridge") -> "bridge"
            move in setOf("calf raise", "standing calf raise", "barbell calf raise") -> "calf"
            move in
                setOf("romanian deadlift", "stiff leg deadlift", "dumbbell romanian deadlift") ->
                "hinge"
            move.endsWith("front raise") -> "raise"
            move in
                setOf(
                    "overhead press",
                    "dumbbell overhead press",
                    "dumbbell shoulder press",
                    "dumbbell single arm shoulder press",
                ) -> "press"
            move.endsWith("curl") &&
                listOf(
                        "biceps",
                        "hammer",
                        "barbell",
                        "ez bar",
                        "reverse curl",
                        "cable curl",
                        "single arm curl",
                    )
                    .any { it in move } &&
                "cross body" !in move -> "curl"
            else -> return
        }
    val autoPlay =
        !journal.profile.reducedMotion && android.animation.ValueAnimator.areAnimatorsEnabled()
    var play by rememberSaveable(title) { mutableStateOf(autoPlay) }
    var slow by rememberSaveable { mutableStateOf(false) }
    val phase = remember(title) { Animatable(0f) }
    var forward by rememberSaveable(title) { mutableStateOf(true) }
    LaunchedEffect(play, slow) {
        while (play) {
            val end = if (forward) 1f else 0f
            val duration = if (slow) 2700 else 1380
            phase.animateTo(
                end,
                tween((duration * kotlin.math.abs(end - phase.value)).toInt().coerceAtLeast(1)),
            )
            forward = !forward
            kotlinx.coroutines.delay(180)
        }
    }
    val tint = accent
    val white = ink
    Glass(Modifier.fillMaxWidth(), tint = tint, padding = 12) {
        Canvas(
            Modifier.fillMaxWidth()
                .height(if (pose == "push" || pose == "bridge") 140.dp else 205.dp)
        ) {
            study(pose, phase.value, tint, white)
        }
        Heading("Motion sketch", if (play) "Pause" else "Play") { play = !play }
        Choices(listOf("Normal", "Slow"), if (slow) "Slow" else "Normal") { slow = it == "Slow" }
        Hint("Side view of the movement pattern. Equipment and grip may vary.")
    }
}
