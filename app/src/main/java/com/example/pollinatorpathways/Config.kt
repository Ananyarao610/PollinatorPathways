package com.example.pollinatorpathways

/**
 * Backend settings. Paste your Lambda Function URL and upload token here.
 * The shared token is acceptable only for this prototype/demo - do not publish a real token.
 */
object Config {
    const val API_URL = "https://l7jgjwtnaank6u43eef5hsmrku0zscsl.lambda-url.eu-west-1.on.aws/ "
    const val UPLOAD_TOKEN = "i8G13KtrZtLMgAz0uhoUURPNvMVKMYjW"

    /** Free key (no account/card) from https://carto.com/basemaps/apikey/ - used for the map background. */
    const val CARTO_KEY = "cb1_5dun_1_f6a9eb573a5792dd1ac331b1"

    /** OpenStreetMap requires map apps to identify themselves; put a real contact address here. */
    const val CONTACT_EMAIL = "ananyarao610@gmail.com"
}
