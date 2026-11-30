# Pollen Pathways 

git remote add origin https://github.com/Ananyarao610/PollinatorPathways.git
## What the app does
- Shows a live camera preview.
- Starts a park survey with GPS logging and video recording.
- Stops the video before processing it.
- Extracts one still frame approximately every 5 seconds (first frame at 0.5 seconds).
- Matches each frame to the nearest GPS fix by timestamp and records the GPS time difference.
- Exports the GPS log CSV and frame metadata CSV.
- Exports a ZIP containing the survey video, extracted JPG frames, and metadata CSVs.
- Stores survey files in app-specific storage under `Movies/PollenPathways/survey_<timestamp>/`.

## Data outputs
- `gps_readings.csv`: sample ID, timestamp, latitude, longitude, accuracy and altitude.
- `frame_metadata.csv`: frame ID, timestamp, video offset, matched latitude/longitude, accuracy, GPS time difference and image filename.
- `survey_<timestamp>.mp4`: original recorded video.
- `frames/frame_*.jpg`: extracted still frames.



## UI update (Assignment 3 preparation)
- Updated the app to a simple bee/flower-inspired cream, honey-yellow and green theme.
- Added a home screen, survey capture screen, and survey completion screen.
- Existing camera recording, GPS collection, frame extraction, CSV exports and ZIP export are retained.
- AWS upload is not implemented in this version yet. Survey files remain on-device and the ZIP export is still available as a local backup. The cloud upload flow will be added once the AWS backend is configured.


## Pollinator Pathways — updated UI and AWS GPS upload

### AWS upload configuration
Open `app/src/main/java/com/example/pollinatorpathways/MainActivity.kt` and find:

```kotlin
private val lambdaUploadUrl = "PASTE_YOUR_LAMBDA_FUNCTION_URL_HERE"
private val uploadToken = "PASTE_YOUR_UPLOAD_TOKEN_HERE"
```

Replace these placeholders with the Lambda Function URL and the same upload token configured in the Lambda environment variables. Do not commit or publicly share a real token. Embedding a shared token in an APK is acceptable only for this prototype/demo; it is not secure for a production app.

The app sends the survey's GPS readings as JSON to Lambda when **Upload to Cloud** is pressed. Lambda stores the GPS batch in S3. The upload uses the same request shape tested with curl:
- `survey_id`
- `readings[]` containing timestamp, latitude, longitude, accuracy, and optional altitude

The camera video and extracted frames remain stored locally and are included in the ZIP export. This version uploads GPS readings only (not video/images).

### UI
The app uses a simple pastel-pink bee/flower theme. After recording, the screen offers **Upload to Cloud**, **View Summary**, and **Save Survey ZIP**. The summary includes the GPS/frame counts and upload status.

### Build and run
Open the project root in Android Studio, allow Gradle sync, then run the `app` configuration on your Android phone. Grant camera and location permissions when prompted.


## AWS upload update (GPS + frames + frame metadata)

This project now sends three request types to the Lambda Function URL:

- `type: gps` — GPS readings JSON
- `type: frame_metadata` — frame timestamps, image names, and matched GPS coordinates
- `type: frame` — one base64-encoded JPEG per request

### Lambda deployment

1. Open the Lambda function used by the app.
2. Replace its handler code with `aws_lambda/lambda_function.py` (handler name: `lambda_function.lambda_handler`).
3. Ensure Lambda environment variables include `UPLOAD_TOKEN` (the rotated token) and optionally `BUCKET_NAME`.
4. Ensure its execution role allows `s3:PutObject` on `arn:aws:s3:::pollen-pathways-ananya-2026/surveys/*`.
5. Deploy the Lambda code.
6. In `MainActivity.kt`, set `lambdaUploadUrl` and `uploadToken` to the Function URL and newly rotated token.
7. Rebuild and install the app.

Uploads are sequential. GPS and metadata are uploaded first, then each frame JPEG. If a request fails, the app reports failure; retrying the upload may create another GPS/metadata object (timestamped) but frame objects are overwritten at the same frame key.

Note: this prototype sends frame images as base64 JSON, so very large images can exceed the Lambda Function URL request limit. If that happens, the next step should be direct presigned S3 uploads from the app.


## Assignment 4 - analysis, map and missions
- New tabs: **Map** (hex map of Dublin green spaces, month slider, bee-reach circle, tap for details), **Weather** (live "can bees fly?" index), **Survey** (the original recorder), **Missions** (unsurveyed spots near you, bee points).
- Uploads now include a `user_id` and per-frame GPS fields; the cloud analyses each frame on arrival and re-aggregates all users' surveys on `survey_complete`.
- Set your Lambda Function URL and token in `Config.kt` (placeholders in shared code - never commit the real token).
- Map tiles come from OpenStreetMap through osmdroid.
