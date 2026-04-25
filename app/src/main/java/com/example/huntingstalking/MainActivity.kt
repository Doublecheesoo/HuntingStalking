package com.example.huntingstalking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.huntingstalking.ui.theme.HuntingStalkingTheme
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class Animal(
    val id: String,
    val name: String,
    val level: Int,
    val maxCluesBeforeMove: Int,
    val startDistanceMin: Int,
    val startDistanceMax: Int,
    val smellRange: Int,
    val sightLevel: Int,
    val hearingLevel: Int
)

data class Clue(
    val fileName: String,
    val type: String,
    val animalId: String
)

data class AnimalWithClues(
    val animal: Animal,
    val clues: List<Clue>
)

data class GeneratedClueSet(
    val targetAnimal: Animal,
    val correctClue: Clue,
    val clues: List<Clue>
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HuntingStalkingTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    HuntingScreen(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun HuntingScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val fusedLocationClient = remember(context) {
        LocationServices.getFusedLocationProviderClient(context)
    }
    var isHuntingStarted by remember { mutableStateOf(false) }
    var isTracking by remember { mutableStateOf(false) }
    var distance by remember { mutableIntStateOf(0) }
    var selectedDifficulty by remember { mutableStateOf("Easy") }
    var animalsWithClues by remember { mutableStateOf(emptyList<AnimalWithClues>()) }
    var targetAnimal by remember { mutableStateOf<Animal?>(null) }
    var correctClue by remember { mutableStateOf<Clue?>(null) }
    var generatedClues by remember { mutableStateOf(emptyList<Clue>()) }
    var selectedClue by remember { mutableStateOf<Clue?>(null) }
    var pendingClue by remember { mutableStateOf<Clue?>(null) }
    var isGenerateClueDialogVisible by remember { mutableStateOf(false) }
    var isGiveClueDialogVisible by remember { mutableStateOf(false) }
    var selectionResult by remember { mutableStateOf("") }
    var preyBearing by remember { mutableStateOf<Float?>(null) }
    var misleadingBearing by remember { mutableStateOf<Float?>(null) }
    var phoneHeading by remember { mutableStateOf<Float?>(null) }
    var isCompassAvailable by remember { mutableStateOf(false) }
    var playerLocation by remember { mutableStateOf<Location?>(null) }
    var preyLocation by remember { mutableStateOf<Location?>(null) }
    var cluesUsed by remember { mutableIntStateOf(0) }
    var stalkingMessage by remember { mutableStateOf("") }
    var encounterStarted by remember { mutableStateOf(false) }
    var arrowTimeRemainingSeconds by remember { mutableIntStateOf(0) }
    var arrowDurationSeconds by remember { mutableIntStateOf(0) }
    var isArrowTimerRunning by remember { mutableStateOf(false) }
    var arrowTimerKey by remember { mutableIntStateOf(0) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { isGranted -> hasLocationPermission = isGranted }
    )

    LaunchedEffect(Unit) {
        if (!hasLocationPermission) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    LocationUpdates(
        fusedLocationClient = fusedLocationClient,
        hasLocationPermission = hasLocationPermission,
        onLocationUpdated = { location -> playerLocation = location }
    )
    CompassHeading(
        onHeadingUpdated = { heading -> phoneHeading = heading },
        onCompassAvailabilityChanged = { isAvailable -> isCompassAvailable = isAvailable }
    )

    DisposableEffect(Unit) {
        onDispose {
            mediaPlayer?.release()
        }
    }

    LaunchedEffect(isTracking) {
        while (isTracking) {
            delay(1_000)
            distance += Random.nextInt(from = 1, until = 6)
        }
    }

    LaunchedEffect(playerLocation, preyLocation) {
        val currentPlayerLocation = playerLocation
        val currentPreyLocation = preyLocation
        preyBearing = if (currentPlayerLocation != null && currentPreyLocation != null) {
            normalizeDegrees(currentPlayerLocation.bearingTo(currentPreyLocation))
        } else {
            null
        }
    }
    LaunchedEffect(isArrowTimerRunning, arrowTimerKey) {
        while (isArrowTimerRunning && arrowTimeRemainingSeconds > 0) {
            delay(1_000)
            arrowTimeRemainingSeconds -= 1
        }

        if (isArrowTimerRunning && arrowTimeRemainingSeconds <= 0) {
            isArrowTimerRunning = false
        }
    }
    val distanceToPreyMeters = playerLocation?.let { currentPlayerLocation ->
        preyLocation?.let { currentPreyLocation ->
            currentPlayerLocation.distanceTo(currentPreyLocation)
        }
    }
    val attackRangeMeters = targetAnimal?.let { it.level * 20 }

    LaunchedEffect(distanceToPreyMeters, attackRangeMeters) {
        val currentDistance = distanceToPreyMeters
        val currentAttackRange = attackRangeMeters
        if (
            currentDistance != null &&
            currentAttackRange != null &&
            currentDistance <= currentAttackRange
        ) {
            encounterStarted = true
            isGiveClueDialogVisible = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Hunting (Stalking)",
            style = MaterialTheme.typography.headlineMedium
        )

        if (!isHuntingStarted) {
            SpacerHeight(24)

            Text(text = "Difficulty")

            SpacerHeight(8)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Easy", "Medium", "Hard").forEach { difficulty ->
                    Button(
                        onClick = { selectedDifficulty = difficulty },
                        colors = if (selectedDifficulty == difficulty) {
                            ButtonDefaults.buttonColors()
                        } else {
                            ButtonDefaults.outlinedButtonColors()
                        }
                    ) {
                        Text(text = difficulty)
                    }
                }
            }

            SpacerHeight(24)

            Button(
                onClick = {
                    isHuntingStarted = true
                    isTracking = false
                    animalsWithClues = loadAnimals(context)
                    targetAnimal = null
                    correctClue = null
                    generatedClues = emptyList()
                    selectedClue = null
                    pendingClue = null
                    isGenerateClueDialogVisible = false
                    isGiveClueDialogVisible = false
                    selectionResult = ""
                    preyBearing = null
                    misleadingBearing = null
                    preyLocation = null
                    cluesUsed = 0
                    stalkingMessage = ""
                    encounterStarted = false
                    arrowTimeRemainingSeconds = 0
                    arrowDurationSeconds = 0
                    isArrowTimerRunning = false
                    arrowTimerKey = 0
                }
            ) {
                Text(text = "Start Hunting")
            }
        }

        if (isHuntingStarted) {
            SpacerHeight(32)

            Button(
                onClick = {
                    mediaPlayer?.release()
                    mediaPlayer = null
                    isHuntingStarted = false
                    isTracking = false
                    distance = 0
                    selectedDifficulty = "Easy"
                    animalsWithClues = emptyList()
                    targetAnimal = null
                    correctClue = null
                    generatedClues = emptyList()
                    selectedClue = null
                    pendingClue = null
                    isGenerateClueDialogVisible = false
                    isGiveClueDialogVisible = false
                    selectionResult = ""
                    preyBearing = null
                    misleadingBearing = null
                    preyLocation = null
                    playerLocation = null
                    cluesUsed = 0
                    stalkingMessage = ""
                    encounterStarted = false
                    arrowTimeRemainingSeconds = 0
                    arrowDurationSeconds = 0
                    isArrowTimerRunning = false
                    arrowTimerKey = 0
                }
            ) {
                Text(text = "Stop Hunt")
            }

            SpacerHeight(24)

            if (!isTracking && targetAnimal == null) {
                Button(
                    onClick = {
                        distance = 0
                        isTracking = true
                        generatedClues = emptyList()
                        selectedClue = null
                        pendingClue = null
                        selectionResult = ""
                        stalkingMessage = ""
                    }
                ) {
                    Text(text = "Start Tracking")
                }
            }

            if (isTracking) {
                SpacerHeight(12)

                Button(
                    onClick = {
                        isTracking = false
                        if (targetAnimal == null) {
                            generatedClues = generateInitialClueSet(
                                animalsWithClues = animalsWithClues,
                                distance = distance
                            )
                            correctClue = null
                            selectedClue = null
                            pendingClue = null
                            selectionResult = ""
                            stalkingMessage = ""
                        }
                    }
                ) {
                    Text(text = "Stop Tracking")
                }
            }

            SpacerHeight(16)

            Text(text = "Distance walked: $distance meters")

            SpacerHeight(16)

            targetAnimal?.let { animal ->
                Text(text = "Clues used: $cluesUsed / ${animal.maxCluesBeforeMove}")

                SpacerHeight(8)

                if (
                    !encounterStarted &&
                    arrowDurationSeconds > 0 &&
                    arrowTimeRemainingSeconds <= 0
                ) {
                    Button(onClick = { isGiveClueDialogVisible = true }) {
                        Text(text = "Give me a clue")
                    }
                }

                if (
                    isGiveClueDialogVisible &&
                    !encounterStarted &&
                    arrowDurationSeconds > 0 &&
                    arrowTimeRemainingSeconds <= 0
                ) {
                    AlertDialog(
                        onDismissRequest = { isGiveClueDialogVisible = false },
                        title = { Text(text = "Need a new clue?") },
                        text = { Text(text = "Are you sure you need a new clue?") },
                        confirmButton = {
                            Button(
                                onClick = {
                                    isGiveClueDialogVisible = false
                        val nextCluesUsed = cluesUsed + 1
                        if (nextCluesUsed > animal.maxCluesBeforeMove) {
                            preyLocation = generateFleeingPreyLocation(
                                playerLocation = playerLocation,
                                preyLocation = preyLocation,
                                targetAnimal = animal
                            )
                            cluesUsed = 0
                            generatedClues = emptyList()
                            correctClue = null
                            selectedClue = null
                            pendingClue = null
                            selectionResult = ""
                            misleadingBearing = null
                            stalkingMessage = "The prey moved. Stalking restarted."
                            encounterStarted = false
                            arrowTimeRemainingSeconds = 0
                            arrowDurationSeconds = 0
                            isArrowTimerRunning = false
                            arrowTimerKey = 0
                        } else {
                            val clueSet = generateClueSetForTarget(
                                animalsWithClues = animalsWithClues,
                                targetAnimal = animal,
                                difficulty = selectedDifficulty
                            )

                            correctClue = clueSet?.correctClue
                            generatedClues = clueSet?.clues.orEmpty()
                            selectedClue = null
                            pendingClue = null
                            selectionResult = ""
                            misleadingBearing = null
                            cluesUsed = nextCluesUsed
                            stalkingMessage = ""
                        }
                                }
                            ) {
                                Text(text = "Yes")
                            }
                        },
                        dismissButton = {
                            Button(onClick = { isGiveClueDialogVisible = false }) {
                                Text(text = "No")
                            }
                        }
                    )
                }

                if (stalkingMessage.isNotBlank()) {
                    SpacerHeight(8)
                    Text(text = stalkingMessage)
                }

                SpacerHeight(16)
            }

            GeneratedClueList(
                targetAnimal = targetAnimal,
                correctClue = correctClue,
                generatedClues = generatedClues,
                selectedClue = selectedClue,
                selectionResult = selectionResult,
                onPlayAudio = { clue ->
                    mediaPlayer?.release()
                    mediaPlayer = playClueAudio(context = context, clue = clue)
                },
                onClueSelected = { clue ->
                    pendingClue = clue
                }
            )

            pendingClue?.let { clue ->
                AlertDialog(
                    onDismissRequest = { pendingClue = null },
                    title = { Text(text = "Are you sure?") },
                    text = { Text(text = "Are you sure about this clue?") },
                    confirmButton = {
                        Button(
                            onClick = {
                                selectedClue = clue
                                if (targetAnimal == null) {
                                    val selectedAnimal = animalsWithClues
                                        .firstOrNull { it.animal.id == clue.animalId }
                                        ?.animal
                                    targetAnimal = selectedAnimal
                                    correctClue = null
                                    misleadingBearing = null
                                    preyLocation = selectedAnimal?.let { animal ->
                                        playerLocation?.let {
                                            generateRandomPreyLocation(
                                                playerLocation = it,
                                                targetAnimal = animal
                                            )
                                        }
                                    }
                                    cluesUsed = 0
                                    encounterStarted = false
                                    selectionResult = "Stalking"
                                    stalkingMessage = if (selectedAnimal != null) {
                                        "You started tracking a ${selectedAnimal.name}"
                                    } else {
                                        "You started tracking an unknown animal"
                                    }
                                } else {
                                    selectionResult = if (clue == correctClue) {
                                        misleadingBearing = null
                                        stalkingMessage = ""
                                        "Correct"
                                    } else {
                                        misleadingBearing = getRandomWrongBearing(preyBearing)
                                        stalkingMessage = "You followed the wrong clue."
                                        "Wrong"
                                    }
                                }
                                arrowDurationSeconds = arrowDurationForDifficulty(selectedDifficulty)
                                arrowTimeRemainingSeconds = arrowDurationSeconds
                                isArrowTimerRunning = true
                                arrowTimerKey += 1
                                pendingClue = null
                            }
                        ) {
                            Text(text = "Yes")
                        }
                    },
                    dismissButton = {
                        Button(onClick = { pendingClue = null }) {
                            Text(text = "No")
                        }
                    }
                )
            }

            if (targetAnimal != null) {
                SpacerHeight(24)

                TrackingDirectionSection(
                    arrowBearing = misleadingBearing ?: preyBearing,
                    preyBearing = preyBearing,
                    phoneHeading = phoneHeading,
                    isCompassAvailable = isCompassAvailable,
                    playerLocation = playerLocation,
                    preyLocation = preyLocation,
                    attackRangeMeters = attackRangeMeters,
                    encounterStarted = encounterStarted,
                    arrowTimeRemainingSeconds = arrowTimeRemainingSeconds,
                    arrowDurationSeconds = arrowDurationSeconds
                )
            }

            SpacerHeight(24)

            AnimalClueList(animalsWithClues = animalsWithClues)
        }
    }
}

fun generateClueSet(
    animalsWithClues: List<AnimalWithClues>,
    difficulty: String
): GeneratedClueSet? {
    val animalsWithAvailableClues = animalsWithClues.filter { it.clues.isNotEmpty() }
    if (animalsWithAvailableClues.isEmpty()) return null

    val target = animalsWithAvailableClues.random()
    val correctClue = target.clues.random()
    val clueCount = when (difficulty) {
        "Easy" -> 4
        "Medium" -> 6
        "Hard" -> 8
        else -> 4
    }
    val falseClues = animalsWithClues
        .flatMap { it.clues }
        .filter { it.animalId != target.animal.id }
        .shuffled()
        .take(clueCount - 1)
    val clues = (falseClues + correctClue).shuffled()

    return GeneratedClueSet(
        targetAnimal = target.animal,
        correctClue = correctClue,
        clues = clues
    )
}

fun generateInitialClueSet(
    animalsWithClues: List<AnimalWithClues>,
    distance: Int
): List<Clue> {
    val clueCount = when {
        distance < 50 -> 3
        distance < 100 -> 4
        else -> 5
    }

    return animalsWithClues
        .flatMap { it.clues }
        .shuffled()
        .take(clueCount)
}

fun generateClueSetForTarget(
    animalsWithClues: List<AnimalWithClues>,
    targetAnimal: Animal,
    difficulty: String
): GeneratedClueSet? {
    val target = animalsWithClues.firstOrNull {
        it.animal.id == targetAnimal.id && it.clues.isNotEmpty()
    } ?: return null
    val correctClue = target.clues.random()
    val clueCount = when (difficulty) {
        "Easy" -> 4
        "Medium" -> 6
        "Hard" -> 8
        else -> 4
    }
    val falseClues = animalsWithClues
        .flatMap { it.clues }
        .filter { it.animalId != targetAnimal.id }
        .shuffled()
        .take(clueCount - 1)
    val clues = (falseClues + correctClue).shuffled()

    return GeneratedClueSet(
        targetAnimal = targetAnimal,
        correctClue = correctClue,
        clues = clues
    )
}

@SuppressLint("MissingPermission")
@Composable
private fun LocationUpdates(
    fusedLocationClient: FusedLocationProviderClient,
    hasLocationPermission: Boolean,
    onLocationUpdated: (Location) -> Unit
) {
    DisposableEffect(fusedLocationClient, hasLocationPermission) {
        if (!hasLocationPermission) {
            return@DisposableEffect onDispose { }
        }

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2_000L
        )
            .setMinUpdateIntervalMillis(1_000L)
            .build()
        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let(onLocationUpdated)
            }
        }

        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let(onLocationUpdated)
        }
        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            Looper.getMainLooper()
        )

        onDispose {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        }
    }
}

@Composable
private fun CompassHeading(
    onHeadingUpdated: (Float) -> Unit,
    onCompassAvailabilityChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    }

    DisposableEffect(sensorManager) {
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (accelerometer == null || magnetometer == null) {
            onCompassAvailabilityChanged(false)
            return@DisposableEffect onDispose { }
        }

        onCompassAvailabilityChanged(true)
        val gravityValues = FloatArray(3)
        val magneticValues = FloatArray(3)
        var hasGravity = false
        var hasMagnetic = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        lowPassFilter(event.values, gravityValues)
                        hasGravity = true
                    }

                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        lowPassFilter(event.values, magneticValues)
                        hasMagnetic = true
                    }
                }

                if (hasGravity && hasMagnetic) {
                    val rotationMatrix = FloatArray(9)
                    val orientation = FloatArray(3)
                    val hasRotation = SensorManager.getRotationMatrix(
                        rotationMatrix,
                        null,
                        gravityValues,
                        magneticValues
                    )
                    if (hasRotation) {
                        SensorManager.getOrientation(rotationMatrix, orientation)
                        onHeadingUpdated(normalizeDegrees(Math.toDegrees(orientation[0].toDouble())))
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sensorManager.registerListener(
            listener,
            accelerometer,
            SensorManager.SENSOR_DELAY_UI
        )
        sensorManager.registerListener(
            listener,
            magnetometer,
            SensorManager.SENSOR_DELAY_UI
        )

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }
}

fun lowPassFilter(input: FloatArray, output: FloatArray) {
    val alpha = 0.15f
    input.forEachIndexed { index, value ->
        output[index] = output[index] + alpha * (value - output[index])
    }
}

fun generateRandomPreyLocation(
    playerLocation: Location,
    targetAnimal: Animal? = null
): Location {
    return generateLocationFrom(
        origin = playerLocation,
        distanceMeters = randomStartDistance(targetAnimal),
        bearingDegrees = Random.nextDouble(from = 0.0, until = 360.0)
    )
}

fun generateFleeingPreyLocation(
    playerLocation: Location?,
    preyLocation: Location?,
    targetAnimal: Animal?
): Location? {
    if (playerLocation == null || preyLocation == null) {
        return playerLocation?.let {
            generateRandomPreyLocation(
                playerLocation = it,
                targetAnimal = targetAnimal
            )
        }
            ?: preyLocation?.let {
                generateLocationFrom(
                    origin = it,
                    distanceMeters = randomStartDistance(targetAnimal),
                    bearingDegrees = Random.nextDouble(from = 0.0, until = 360.0)
                )
            }
    }

    val fleeBearing = playerLocation.bearingTo(preyLocation) +
        Random.nextDouble(from = -90.0, until = 90.0)
    val fleeDistance = randomStartDistance(targetAnimal)

    return generateLocationFrom(
        origin = preyLocation,
        distanceMeters = fleeDistance,
        bearingDegrees = fleeBearing
    )
}

fun randomStartDistance(targetAnimal: Animal?): Double {
    val minDistance = targetAnimal?.startDistanceMin ?: 50
    val maxDistance = targetAnimal?.startDistanceMax ?: 200

    return if (minDistance > 0 && maxDistance > minDistance) {
        Random.nextDouble(from = minDistance.toDouble(), until = maxDistance.toDouble())
    } else {
        Random.nextDouble(from = 50.0, until = 200.0)
    }
}

fun generateLocationFrom(
    origin: Location,
    distanceMeters: Double,
    bearingDegrees: Double
): Location {
    val earthRadiusMeters = 6_371_000.0
    val bearingRadians = Math.toRadians(bearingDegrees)
    val latitudeRadians = Math.toRadians(origin.latitude)
    val longitudeRadians = Math.toRadians(origin.longitude)
    val angularDistance = distanceMeters / earthRadiusMeters

    val preyLatitudeRadians = asin(
        sin(latitudeRadians) * cos(angularDistance) +
            cos(latitudeRadians) * sin(angularDistance) * cos(bearingRadians)
    )
    val preyLongitudeRadians = longitudeRadians + atan2(
        sin(bearingRadians) * sin(angularDistance) * cos(latitudeRadians),
        cos(angularDistance) - sin(latitudeRadians) * sin(preyLatitudeRadians)
    )
    val preyLongitude = ((Math.toDegrees(preyLongitudeRadians) + 540.0) % 360.0) - 180.0

    return Location("generated_prey").apply {
        latitude = Math.toDegrees(preyLatitudeRadians)
        longitude = preyLongitude
    }
}

fun formatCoordinate(coordinate: Double): String {
    return String.format(Locale.US, "%.6f", coordinate)
}

fun formatDegrees(degrees: Float?): String {
    return if (degrees == null) {
        "unavailable"
    } else {
        "${String.format(Locale.US, "%.0f", degrees)}\u00B0"
    }
}

fun normalizeDegrees(degrees: Float): Float {
    return ((degrees % 360f) + 360f) % 360f
}

fun normalizeDegrees(degrees: Double): Float {
    return normalizeDegrees(degrees.toFloat())
}

fun getRandomWrongBearing(correctBearing: Float?): Float {
    val baseBearing = correctBearing ?: Random.nextDouble(from = 0.0, until = 360.0).toFloat()
    val offset = Random.nextDouble(from = 90.0, until = 270.0)
    return normalizeDegrees(baseBearing + offset.toFloat())
}

fun arrowDurationForDifficulty(difficulty: String): Int {
    return when (difficulty) {
        "Easy" -> 5 * 60
        "Medium" -> 2 * 60
        "Hard" -> 40
        else -> 2 * 60
    }
}

fun loadAnimals(context: Context): List<AnimalWithClues> {
    val assetManager = context.assets
    val animalFolders = assetManager.list("animal_clues").orEmpty()

    return animalFolders.mapNotNull { folder ->
        try {
            val folderPath = "animal_clues/$folder"
            val animalJson = assetManager.open("$folderPath/animal.json")
                .bufferedReader()
                .use { it.readText() }
            val jsonObject = JSONObject(animalJson)
            val startDistance = jsonObject.getJSONObject("startDistance")
            val animal = Animal(
                id = jsonObject.getString("id"),
                name = jsonObject.getString("name"),
                level = jsonObject.getInt("level"),
                maxCluesBeforeMove = jsonObject.getInt("maxCluesBeforeMove"),
                startDistanceMin = startDistance.getInt("min"),
                startDistanceMax = startDistance.getInt("max"),
                smellRange = jsonObject.getInt("smellRange"),
                sightLevel = jsonObject.getInt("sightLevel"),
                hearingLevel = jsonObject.getInt("hearingLevel")
            )
            val clues = assetManager.list(folderPath)
                .orEmpty()
                .mapNotNull { fileName ->
                    val type = when (fileName.substringAfterLast('.', "").lowercase()) {
                        "jpg", "jpeg", "png" -> "image"
                        "mp3" -> "audio"
                        else -> null
                    }

                    type?.let {
                        Clue(
                            fileName = fileName,
                            type = it,
                            animalId = animal.id
                        )
                    }
                }

            AnimalWithClues(animal = animal, clues = clues)
        } catch (_: Exception) {
            null
        }
    }
}

fun loadClueImage(context: Context, clue: Clue): ImageBitmap? {
    return try {
        val assetPath = "animal_clues/${clue.animalId}/${clue.fileName}"
        context.assets.open(assetPath).use { inputStream ->
            BitmapFactory.decodeStream(inputStream)?.asImageBitmap()
        }
    } catch (_: Exception) {
        null
    }
}

fun playClueAudio(context: Context, clue: Clue): MediaPlayer? {
    return try {
        val assetPath = "animal_clues/${clue.animalId}/${clue.fileName}"
        val assetFileDescriptor = context.assets.openFd(assetPath)
        MediaPlayer().apply {
            setDataSource(
                assetFileDescriptor.fileDescriptor,
                assetFileDescriptor.startOffset,
                assetFileDescriptor.length
            )
            assetFileDescriptor.close()
            setOnCompletionListener { player -> player.release() }
            prepare()
            start()
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun TrackingDirectionSection(
    arrowBearing: Float?,
    preyBearing: Float?,
    phoneHeading: Float?,
    isCompassAvailable: Boolean,
    playerLocation: Location?,
    preyLocation: Location?,
    attackRangeMeters: Int?,
    encounterStarted: Boolean,
    arrowTimeRemainingSeconds: Int,
    arrowDurationSeconds: Int
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val relativeAngle = if (arrowBearing != null && phoneHeading != null) {
            normalizeDegrees(arrowBearing - phoneHeading)
        } else {
            null
        }
        val arrowOpacity = if (arrowDurationSeconds > 0) {
            (arrowTimeRemainingSeconds.toFloat() / arrowDurationSeconds.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val isArrowVisible = arrowTimeRemainingSeconds > 0 && arrowOpacity > 0f

        Text(
            text = "Tracking Phase Started",
            style = MaterialTheme.typography.titleMedium
        )

        SpacerHeight(8)

        Text(text = "Attack range: ${attackRangeMeters ?: 0} meters")
        Text(
            text = "Encounter status: " +
                if (encounterStarted) "Attack phase started" else "Stalking..."
        )

        if (encounterStarted) {
            Text(text = "You reached the prey!")
            Text(text = "Attack phase started.")
        }

        SpacerHeight(8)

        if (playerLocation == null || preyLocation == null || preyBearing == null) {
            Text(text = "Waiting for GPS...")
            Text(text = "Player coordinates: unavailable")
            Text(text = "Prey coordinates: unavailable")
            Text(text = "Distance to prey: unavailable")
            return@Column
        }

        if (!isCompassAvailable || phoneHeading == null || relativeAngle == null) {
            Text(text = "Compass unavailable")
        }

        if (isArrowVisible) {
            SpacerHeight(24)

            Text(
                text = "\u2191",
                modifier = Modifier
                    .rotate(relativeAngle ?: 0f)
                    .alpha(arrowOpacity),
                fontSize = 180.sp
            )

            SpacerHeight(24)
        } else {
            Text(text = "Direction lost. Ask for a new clue.")
        }

        Text(text = "Phone heading: ${formatDegrees(phoneHeading)}")
        Text(text = "Prey bearing: ${formatDegrees(preyBearing)}")
        Text(text = "Relative angle: ${formatDegrees(relativeAngle)}")
        Text(text = "Arrow time remaining: $arrowTimeRemainingSeconds seconds")
        Text(text = "Arrow opacity: ${(arrowOpacity * 100).toInt()}%")
        Text(
            text = "Player coordinates: ${formatCoordinate(playerLocation.latitude)}, " +
                formatCoordinate(playerLocation.longitude)
        )
        Text(
            text = "Prey coordinates: ${formatCoordinate(preyLocation.latitude)}, " +
                formatCoordinate(preyLocation.longitude)
        )
        Text(text = "Distance to prey: ${playerLocation.distanceTo(preyLocation).toInt()} meters")
    }
}

@Composable
private fun GeneratedClueList(
    targetAnimal: Animal?,
    correctClue: Clue?,
    generatedClues: List<Clue>,
    selectedClue: Clue?,
    selectionResult: String,
    onPlayAudio: (Clue) -> Unit,
    onClueSelected: (Clue) -> Unit
) {
    if (generatedClues.isEmpty()) {
        Text(text = "No clue set generated yet")
        return
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (targetAnimal == null) {
            Text(
                text = "Select a clue to begin stalking",
                style = MaterialTheme.typography.titleMedium
            )
        } else {
            Text(
                text = "Target animal: ${targetAnimal.name}",
                style = MaterialTheme.typography.titleMedium
            )
        }

        SpacerHeight(8)

        if (selectedClue == null) {
            generatedClues.forEach { clue ->
                ClueCard(
                    clue = clue,
                    onPlayAudio = { onPlayAudio(clue) },
                    onClueSelected = { onClueSelected(clue) }
                )

                SpacerHeight(8)
            }
        }

        selectedClue?.let { clue ->
            SpacerHeight(8)
            if (targetAnimal == null || selectionResult == "Stalking") {
                Text(text = "Selected clue: ${clue.fileName}")
            } else {
                Text(text = "${selectionResult} clue selected")
                Text(text = "Selected clue: ${clue.fileName}")
            }
            Text(text = "Result: $selectionResult")
        }
    }
}

@Composable
private fun ClueCard(
    clue: Clue,
    onPlayAudio: () -> Unit,
    onClueSelected: () -> Unit
) {
    val context = LocalContext.current
    val imageBitmap = remember(clue) {
        if (clue.type == "image") loadClueImage(context = context, clue = clue) else null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClueSelected)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = clue.fileName)

            SpacerHeight(8)

            if (clue.type == "image") {
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = clue.fileName,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(text = "Image failed to load")
                }
            } else if (clue.type == "audio") {
                Button(onClick = onPlayAudio) {
                    Text(text = "Play Sound")
                }
            }

            SpacerHeight(8)
            Text(text = "${clue.type} clue")
            Text(text = "DEBUG animalId: ${clue.animalId}")
        }
    }
}

@Composable
private fun AnimalClueList(animalsWithClues: List<AnimalWithClues>) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        animalsWithClues.forEach { animalWithClues ->
            Text(
                text = "${animalWithClues.animal.name} - Level ${animalWithClues.animal.level}",
                style = MaterialTheme.typography.titleMedium
            )

            animalWithClues.clues.forEach { clue ->
                Text(text = "${clue.fileName} - ${clue.type}")
            }

            SpacerHeight(16)
        }
    }
}

@Composable
private fun SpacerHeight(height: Int) {
    Spacer(modifier = Modifier.height(height.dp))
}

@Preview(showBackground = true)
@Composable
fun HuntingScreenPreview() {
    HuntingStalkingTheme {
        HuntingScreen()
    }
}
