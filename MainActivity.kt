fun requestOverlayAndStart() {
    if (!Settings.canDrawOverlays(this)) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivityForResult(intent, 1001)
    } else {
        startOverlayService()
    }
}

private fun startOverlayService() {
    val intent = Intent(this, OverlayTimerService::class.java)
    ContextCompat.startForegroundService(this, intent)
}
