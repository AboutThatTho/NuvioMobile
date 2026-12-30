package com.nuvio.tv.cameras

import android.content.Context
import android.widget.Toast
import com.nuvio.tv.R

/** A remote button set to the camera in Button Mapper. */
internal object CameraButton {
    /** Shows the camera watched last in the picture-in-picture window; pressed again, closes it. */
    fun press(context: Context) {
        if (CameraView.camera != null) return CameraView.close()
        val camera = Cameras.last(context)
        if (camera != null) CameraView.open(camera, fullScreen = false)
        else Toast.makeText(context, R.string.button_mapper_camera_none, Toast.LENGTH_LONG).show()
    }
}
