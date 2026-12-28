package app.cash.paparazzi.internal.differs

import app.cash.paparazzi.Differ

internal object PixelPerfect : Differ by RowDiffer(offByTwo = false)
