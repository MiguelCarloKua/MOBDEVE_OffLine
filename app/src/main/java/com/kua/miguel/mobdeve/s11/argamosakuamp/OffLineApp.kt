package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.app.Application

class OffLineApp : Application() {
    val graph: Graph by lazy { Graph.real(this) }
}
