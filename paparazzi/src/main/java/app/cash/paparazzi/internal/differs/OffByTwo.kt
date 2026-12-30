package app.cash.paparazzi.internal.differs

import app.cash.paparazzi.Differ

internal object OffByTwo : Differ by RowDiffer(offByTwo = true)
