// OnnxStubs.swift — used only by CI (the `ios-build` job in .github/workflows/ci.yml).
//
// Microsoft no longer publishes the ONNX Runtime Swift package, so CI leaves out the
// files that `import OnnxRuntimeBindings` and type-checks the rest against these
// stand-ins. They mirror only what RTMPoseBackend.swift uses from YoloxDetector.swift
// and RtmposeEstimator.swift: change them together. Keep this file outside TTCoach/
// so XcodeGen never adds it to the app.

import CoreVideo
import Foundation

struct BoundingBox: Equatable {
    let x1: Float
    let y1: Float
    let x2: Float
    let y2: Float
    let score: Float
}

struct YoloxDetector {

    init(
        bundleResource name: String,
        in bundle: Bundle = .main,
        scoreThreshold: Float = RTMPoseMath.detScoreThreshold
    ) throws {
        fatalError()
    }

    init(modelPath: String, scoreThreshold: Float = RTMPoseMath.detScoreThreshold) throws {
        fatalError()
    }

    func detect(pixelBuffer: CVPixelBuffer, imageWidth: Int, imageHeight: Int) -> [BoundingBox] {
        fatalError()
    }
}

struct RtmposeEstimator {

    static let keypointCount = 17

    init(bundleResource name: String, in bundle: Bundle = .main) throws {
        fatalError()
    }

    init(modelPath: String) throws {
        fatalError()
    }

    func estimate(
        pixelBuffer: CVPixelBuffer,
        bbox: BoundingBox,
        imageWidth: Int,
        imageHeight: Int
    ) -> (keypoints: [SIMD2<Float>], scores: [Float]) {
        fatalError()
    }
}
