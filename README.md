# Filtre

App Android personnelle : à chaque photo prise avec l'appareil photo, une **copie** filtrée est créée dans
`Pictures/Filtré` ; l'original ne change pas. Les filtres sont des presets Lightroom (`.xmp`), appliqués dans l'ordre
(un preset ne change que les réglages qu'il contient, comme dans Lightroom). Tout se fait sur le téléphone : aucune
photo ne sort.

- **Moteur** : [LightCraft](https://github.com/storytold/lightcraft) (MIT/Apache-2.0), via son portage Android
  [bearcraft-studios/lightcraft-android](https://github.com/bearcraft-studios/lightcraft-android) (commit épinglé dans
  `tools/moteur.sh`). `rust/filtre` est le petit programme `filtre <photo> <sortie.jpg> <preset.xmp>…`, livré dans
  l'APK comme `libfiltre.so` et lancé par l'app.
- **Déclencheur** : JobScheduler (content trigger sur MediaStore) ; reposé au démarrage et après une mise à jour.
- **Presets** : choisis dans l'app (copiés dans son espace privé). Aucun preset n'est dans ce dépôt.
- **Mise à jour** : comme Dictée, Apprendre, Notes, Pim : `version.json` de la dernière release, SHA-256 et signature
  vérifiés, puis l'écran système d'installation.

## Construire

```sh
export ANDROID_NDK_HOME=~/android-sdk/ndk/29.0.14206865   # NDK r29, + rustup et cargo-ndk
tools/moteur.sh                                           # → app/src/main/jniLibs/arm64-v8a/libfiltre.so
./gradlew test assembleDebug
```

La CI (`.github/workflows/release.yml`) fait la même chose à chaque push sur `main` et publie l'APK signée.
