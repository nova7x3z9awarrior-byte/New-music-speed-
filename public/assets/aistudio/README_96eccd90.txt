ANDROID LOGO XML PACKAGE

Contents:
- drawable/ic_app_logo.xml: scalable transparent vector logo.
- drawable/splash_logo.xml: splash-safe reference to the same logo.
- drawable/splash_screen.xml: black background + centered 280dp logo.
- drawable/ic_launcher_background.xml: black adaptive-icon background.
- mipmap-anydpi-v26/ic_launcher.xml: Android adaptive launcher icon.

The vector uses a 512 x 512 viewport and 512dp intrinsic size. It is resolution
independent (not a bitmap), so it remains crisp when rendered at 4K or larger.

Integration:
1. Copy the drawable/ contents into app/src/main/res/drawable/.
2. Copy mipmap-anydpi-v26/ic_launcher.xml into app/src/main/res/mipmap-anydpi-v26/.
3. Set android:icon="@mipmap/ic_launcher" in the application manifest.
4. For a classic drawable splash, use @drawable/splash_screen as the window
   background where appropriate. For Android 12+, use the SplashScreen API and
   set the icon to @drawable/ic_app_logo (or a dedicated appropriately sized
   splash icon); set the splash background to black.

Note: the vector is a clean, scalable redraw of the supplied reference, not a
pixel-for-pixel trace. The artwork is centered with transparent outer space.
