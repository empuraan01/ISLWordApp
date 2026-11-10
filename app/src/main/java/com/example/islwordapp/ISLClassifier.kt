package com.example.islwordapp

import android.content.Context
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.flex.FlexDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Runs the v6 20-word BiGRU model. Not thread-safe: call [predict] and
 * [close] from a single thread (HandSignPipeline uses one inference thread).
 */
class ISLClassifier(private val context: Context) {

    data class Prediction(
        val label: String,
        val confidence: Float,
        val probabilities: FloatArray,
        val isReliable: Boolean,
        val top2Label: String,
        val top2Confidence: Float,
        val margin: Float
    )

    val labels: List<String> = context.assets.open("labels.txt")
        .bufferedReader()
        .readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    private val sequenceLength = 100
    private val numClasses = labels.size

    // Safety thresholds for real-time prediction
    private val minConfidence = 0.70f
    private val minMargin = 0.20f

    private val flexDelegate = FlexDelegate()

    // File name says 10-word, but this is the 20-word v6 model
    // (see preprocessing_config_20words_v6.json).
    private val interpreter: Interpreter = Interpreter(
        loadModelFile("isl_10word_model.tflite"),
        Interpreter.Options().addDelegate(flexDelegate)
    )

    private fun loadModelFile(assetName: String): MappedByteBuffer {
        val fd = context.assets.openFd(assetName)
        FileInputStream(fd.fileDescriptor).use { inputStream ->
            return inputStream.channel.map(
                FileChannel.MapMode.READ_ONLY,
                fd.startOffset,
                fd.declaredLength
            )
        }
    }

    /** [sequence] is 100 frames x 126 landmark features. */
    fun predict(sequence: Array<FloatArray>): Prediction {
        require(sequence.size == sequenceLength) {
            "Expected $sequenceLength frames, got ${sequence.size}"
        }

        // 100 x 126 landmarks -> 100 x 252 (normalized position + motion)
        val features = FeaturePreprocessor.buildInput(sequence)

        val inputBuffer = ByteBuffer
            .allocateDirect(sequenceLength * FeaturePreprocessor.TOTAL_FEATURES * 4)
            .order(ByteOrder.nativeOrder())
        for (row in features) for (v in row) inputBuffer.putFloat(v)
        inputBuffer.rewind()

        val output = Array(1) { FloatArray(numClasses) }
        interpreter.run(inputBuffer, output)
        val probs = output[0]

        val sortedIndices = probs.indices.sortedByDescending { probs[it] }
        val top1Index = sortedIndices[0]
        val top2Index = if (sortedIndices.size > 1) sortedIndices[1] else top1Index

        val top1Confidence = probs[top1Index]
        val top2Confidence = probs[top2Index]
        val margin = top1Confidence - top2Confidence

        return Prediction(
            label = labels[top1Index],
            confidence = top1Confidence,
            probabilities = probs,
            isReliable = top1Confidence >= minConfidence && margin >= minMargin,
            top2Label = labels[top2Index],
            top2Confidence = top2Confidence,
            margin = margin
        )
    }

    fun close() {
        interpreter.close()
        flexDelegate.close()
    }
}
