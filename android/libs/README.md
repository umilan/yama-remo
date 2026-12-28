# Bundled libraries

- `spongycastle-core-1.58.0.0.jar`: Spongy Castle 1.58 (Bouncy Castle repackaged as
  `org.spongycastle`, so it doesn't clash with Android's own copy), from Maven Central
  `com.madgag.spongycastle:core:1.58.0.0`. MIT-style Bouncy Castle licence.
  Used by `ModernTls.java`: Android 4.2's TLS has no AES-GCM ciphers, and Spotify refuses it.
