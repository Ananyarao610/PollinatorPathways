# Pollen Pathways 

The project was inspired by a recent fact I came across - A solitary bee won’t fly more than about 200 metres to find food.

## What the app does 
The app is a flower map of Dublin’s green spaces. Each park is split into hexagonal cells and is assigned a score and a tier - Desert (hardly any flowers), Snack (some) or Buffet (plenty of flowers).
A flower rich patch is useless for bees if it is too cold, windy or wet to fly. So, live weather data is used to find out if solitary bees and bumblebees can fly right now, and also shows the best window today and an hour by hour chart. 
Each hexagon on the map can be tapped to open a detailed view of the analysis - the park, the tier, the plants and pollinators recorded for that kind of habitat, and a bee-reach circle (200 m for solitary bees or 1 km for bumblebees) that counts how many flower rich cells are within reach. 


## Survey of parks
Survey shows a live camera preview.It starts a park survey with GPS logging and video recording.
Stops the video before processing it.Extracts one still frame approximately every 5 seconds (first frame at 0.5 seconds). Matches each frame to the nearest GPS fix by timestamp and records the GPS time difference. Exports the GPS log CSV and frame metadata CSV.
Exports a ZIP containing the survey video, extracted JPG frames, and metadata CSVs. Stores survey files in app-specific storage under Movies/PollenPathways/survey_<timestamp>/.

## Data outputs of Survey
- `gps_readings.csv`: sample ID, timestamp, latitude, longitude, accuracy and altitude.
- `frame_metadata.csv`: frame ID, timestamp, video offset, matched latitude/longitude, accuracy, GPS time difference and image filename.
- `survey_<timestamp>.mp4`: original recorded video.
- `frames/frame_*.jpg`: extracted still frames.


## Technical Architecture
The app is built using Android (Kotlin), with AWS handling the backend processing and storage.

The Android app records survey data using the phone's camera and GPS. Once a survey is complete, the data is uploaded to an API Lambda through an HTTPS endpoint. The Lambda processes the uploaded frames using my flower detection and analysis logic, matches observations to H3 hexagonal cells, and updates the pollinator scores. The processed data is stored in Amazon S3 and made available to the app through API requests.

A separate Weather Lambda runs hourly through EventBridge. It fetches weather data from Open-Meteo, calculates a bee flight index and identifies suitable flying windows.


### Running the app

The easiest way to try the app is to use the APK included in this repository.

Download the APK from the repository.

Install it on an Android device.

Allow the required camera and location permissions.

Open the app and explore the map, weather and missions tabs. You can also record a survey and upload it.

### Build and run
Open the project root in Android Studio, allow Gradle sync, then run the `app` configuration on your Android phone. Grant camera and location permissions when prompted.
If you do not have an android phone, an emulator can be used which has been configured in the project folder.



