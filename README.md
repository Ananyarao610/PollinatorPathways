# Pollen Pathways 

The project was inspired by a recent fact I came across - A solitary bee won’t fly more than about 200 metres to find food.

## What the app does 
The app is a flower map of Dublin’s green spaces. Users can record surveys of parks of their choice. A survey consists of video with GPS data. Flower density is calculated from the uploaded survey data and plotted on the map.On the map, each park is split into hexagonal cells and is assigned a score and a tier based on flower density - Desert (hardly any flowers), Snack (some) or Buffet (plenty of flowers).
Each hexagon on the map can be tapped to open a detailed view of the analysis - the park, the tier, the plants and pollinators recorded for that kind of habitat, and a bee-reach circle (200 m for solitary bees or 1 km for bumblebees) that counts how many flower rich cells are within reach. 

A flower rich patch is useless for bees if it is too cold, windy or wet to fly. So, live weather data is used to find out if solitary bees and bumblebees can fly right now, and also shows the best window today and an hour by hour chart. 

## Survey of parks
Survey shows a live camera preview.It starts a park survey with GPS logging and video recording.
Stops the video before processing it.
Extracts one still frame approximately every 5 seconds (first frame at 0.5 seconds). Matches each frame to the nearest GPS fix by timestamp and records the GPS time difference. Exports the GPS log CSV and frame metadata CSV.
The collected GPS data, frame metadata and images are uploaded to AWS directly from the app using a HTTPS Post request. I wrote an AWS Lambda function to make this possible, and the post request is sent to the lambda function URL. 
As of now, 17 surveys are recorded, mainly around parks around the city center in Dublin.

## Data outputs of Survey
- `gps_readings.csv`: sample ID, timestamp, latitude, longitude, accuracy and altitude.
- `frame_metadata.csv`: frame ID, timestamp, video offset, matched latitude/longitude, accuracy, GPS time difference and image filename.
- `survey_<timestamp>.mp4`: original recorded video.
- `frames/frame_*.jpg`: extracted still frames.


## Technical Architecture
The app is built using Android (Kotlin), with AWS handling the backend processing and storage.

The Android app records survey data using the phone's camera and GPS. Once a survey is complete, the data is uploaded to an API Lambda through an HTTPS endpoint. The Lambda processes the uploaded frames using my flower detection and analysis logic, matches observations to H3 hexagonal cells, and updates the pollinator scores. The processed data is stored in Amazon S3 and made available to the app through API requests.

A separate Weather Lambda runs hourly through EventBridge. It fetches weather data from Open-Meteo, calculates a bee flight index and identifies suitable flying windows.

## Processing the data 

#### Cleaning the frames
Surveys were done on a walk with a phone, so some readings were poor. A frame is dropped if its matched GPS reading is more than 2 seconds away, if the reported GPS accuracy is worse than 30 m, or if it falls more than about 130 m from any park cell. When the existing surveys were run through this, 1547 rows became 868 unique frames and 772 frames were finally used.

#### Spotting flowers in the photos
A colour-based detector was written for this, and it runs via a lambda function on AWS. The exact logic used in the dectector is as follows - each photo is shrunk to 160 by 284 pixels and converted to hue, saturation and brightness. Every pixel is labelled pink, purple, blue, yellow, orange or white if it falls in a petal-like range. Neighbouring pixels are grouped into blobs, and only flower-sized blobs are kept, since huge blobs are usually leaves, sky or walls. The result for each frame is the share of the picture covered by flower-like blobs plus the dominant colours. The first version flagged about 56% of the frames as having a flower cover. The second version was created by loosening the colour ranges and adding small white blobs, and the accuracy was brought to 80%. The lowest scoring frames turned out to be a mix of genuine misses (pale pink roses, white blooms) and frames with truly no flowers (gravel paths, hedges). 

#### Placing frames on the map
Each frame is matched to the nearest hexagon centre within about 130 m. The hexagons come from the Dublin City Council park outlines, converted to H3 cells at resolution 10 (roughly 65 m edges, 1.5 ha). That conversion is done once the survey is completed and uploaded to S3.

#### Mixing research data with survey data
The two sources are very different - the Dryad data is historical, summer only and sparse, while the surveys are all from August and November so they are autumn only and cover only the parks around the city center.
To calculate the density of flowers in each park, a score is assigned to each hexagon in the park based on the flower data available for those GPS coordinates. This combines the Historical data’s score as a research prior and adds on the surveyed data’s score.
The score is calculated as:
score = (3 × research prior + weighted evidence) / (3 + total weight)

The prior is treated as approximately three frames’ worth of evidence. As survey observations accumulate, the score moves towards the measured evidence.
Scores below 0.15 are marked as Desert, below 0.40 a Snack and above that a Buffet. A cell with no frames from survey just shows its Research prior and is labelled as estimated.

#### Using the weather
Flowers are only useful for bees if they can fly. A flight index from 0 to 1 is calculated from temperature, wind and rain. Solitary bees need at least 12°C and stop at a wind of 6 m/s, bumblebees cope down to 8°C and up to 9 m/s. Rain of 0.3 mm/h or more stops everything. The general limits come from beekeeping and pollination guidance (links in the annex), but the exact bumblebee cut-offs are an assumption. 
Weather is used in three ways: the live “can bees fly?” display. We also display trust weight on every survey (a survey recorded in rain or strong wind counts for less), We also calculate the best window of the day for bumblebee and solitary bees, which is the emulated actuation.

### Running the app

The easiest way to try the app is to use the APK included in this repository.
Download the APK from the repository.
Install it on an Android device.
Allow the required camera and location permissions.
Open the app and explore the map, weather and missions tabs. You can also record a survey and upload it.

### Build and run
Open the project root in Android Studio, allow Gradle sync, then run the `app` configuration on your Android phone. Grant camera and location permissions when prompted.
If you do not have an android phone, an emulator can be used which has been configured in the project folder.



