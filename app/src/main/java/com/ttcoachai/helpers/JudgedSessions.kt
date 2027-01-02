package com.ttcoachai.helpers

import com.ttcoachai.models.TrainingSession

/** A session with no judged stroke has no accuracy (it is stored as 0): leave it out of accuracy
 *  averages and trends. An extension, so Firestore does not map it as a field. */
internal fun TrainingSession.hasJudgedStrokes(): Boolean = strokeCount > 0
