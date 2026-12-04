# Eclipse Calculator API Testing Guide

This document contains all the information required to test the Satellite Eclipse Calculator REST API, including sample requests and TLE (Two-Line Element) data for various satellites.

## Basic API Information

- **Base URL**: `http://localhost:8081/satellite-eclipse/api`
- **Main Endpoint**: `/eclipse/calculate`
- **Full Endpoint**: `http://localhost:8081/satellite-eclipse/api/eclipse/calculate`
- **HTTP Method**: POST
- **Data Format**: JSON
- **Dependencies**: Orekit library for orbital calculations and astronomical data

## Data Models for Requests

### Request Format

The API expects a JSON request in the following format:

```json
{
  "tle": {
    "satelliteName": "SATELLITE_NAME",
    "line1": "FIRST_TLE_LINE",
    "line2": "SECOND_TLE_LINE"
  },
  "startDate": "START_DATE_ISO8601",
  "endDate": "END_DATE_ISO8601",
  "stepInSeconds": 60
}
```

`stepInSeconds` is optional and defaults to `60`. It must be a positive JSON integer.

### Sample TLE Data

The following examples demonstrate API requests using different satellite TLE records. The GPS BIIR-07 example is intentionally invalid and is included to demonstrate the API's HTTP 400 validation response.

#### 1. International Space Station (ISS)

```json
{
  "tle": {
    "satelliteName": "ISS (ZARYA)",
    "line1": "1 25544U 98067A   26337.07034294  .00006563  00000+0  12413-3 0  9993",
    "line2": "2 25544  51.6310 184.3015 0007384  89.8975 270.2860 15.49694823597937"
  },
  "startDate": "2026-12-02T00:00:00Z",
  "endDate": "2026-12-03T00:00:00Z",
  "stepInSeconds": 60
}

```

#### 2. NOAA-19 Weather Satellite

```json
{
"tle": {
"satelliteName": "NOAA 19",
"line1": "1 33591U 09005A   26335.88484444  .00000006  00000-0  27296-4 0  9994",
"line2": "2 33591  98.9357  46.7278 0012759 275.9814  83.9904 14.13496288918173"
},
"startDate": "2026-12-01T00:00:00Z",
"endDate": "2026-12-02T12:00:00Z",
"stepInSeconds": 60
}
```

#### 3. Sentinel-2A Earth Observation Satellite

```json
{
  "tle": {
    "satelliteName": "SENTINEL-2A",
    "line1": "1 40697U 15028A   26335.90686093 -.00000089  00000-0 -17244-4 0  9993",
    "line2": "2 40697  98.5650  48.2955 0001226  92.4093 267.7231 14.30820404597715"
  },
  "startDate": "2026-12-01T00:00:00Z",
  "endDate": "2026-12-02T12:00:00Z",
  "stepInSeconds": 10
}
```

#### 4. GPS IIR-M Satellite (PRN 07) — Intentionally Invalid TLE

```json
{
  "tle": {
    "satelliteName": "GPS BIIR-07",
    "line1": "1 28874U 05038A   25084.53313657  .00000072  00000-0  00000-0 0  9994",
    "line2": "2 28874  55.7782 114.9025 0090068 248.1830 110.9596  2.00559640142150"
  },
  "startDate": "2025-03-25T00:00:00Z",
  "endDate": "2025-03-26T00:00:00Z"
}
```

**Expected response:** HTTP 400 Bad Request

The API rejects this request because both TLE lines have invalid checksums.

```json
{
  "error": "Invalid TLE: check the format, identifiers, and checksums."
}
```

#### 5. Iridium-133 Communication Satellite

```json
{
  "tle": {
    "satelliteName": "IRIDIUM 133",
    "line1": "1 43571U 18061F   25084.51862997  .00000069  00000-0  17697-4 0  9991",
    "line2": "2 43571  86.3994 189.6022 0002036  89.9756 270.1679 14.34217841345968"
  },
  "startDate": "2025-03-25T00:00:00Z",
  "endDate": "2025-03-25T12:00:00Z",
  "stepInSeconds": 60
}
```

## Methods for Testing the API

### Prerequisites

The project requires Java 17. The Maven wrapper is included.

From Windows Command Prompt or PowerShell, from the repository root:

```bat
mvnw.cmd spring-boot:run
```

The API then listens on port `8081`.

### 1. Using cURL

You can test the API using cURL with the following command:

```bash
curl -X POST http://localhost:8081/satellite-eclipse/api/eclipse/calculate \
  -H "Content-Type: application/json" \
  -d '{
    "tle": {
      "satelliteName": "IRIDIUM 133",
      "line1": "1 43571U 18061F   25084.51862997  .00000069  00000-0  17697-4 0  9991",
      "line2": "2 43571  86.3994 189.6022 0002036  89.9756 270.1679 14.34217841345968"
    },
    "startDate": "2025-03-25T00:00:00Z",
    "endDate": "2025-03-25T12:00:00Z",
    "stepInSeconds": 60
  }'
```

### 2. Using PowerShell

This example uses `Invoke-RestMethod`, which submits the JSON string as the request body:

```powershell
$body = @'
{
  "tle": {
    "satelliteName": "IRIDIUM 133",
    "line1": "1 43571U 18061F   25084.51862997  .00000069  00000-0  17697-4 0  9991",
    "line2": "2 43571  86.3994 189.6022 0002036  89.9756 270.1679 14.34217841345968"
  },
  "startDate": "2025-03-25T00:00:00Z",
  "endDate": "2025-03-25T12:00:00Z",
  "stepInSeconds": 60
}
'@

Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8081/satellite-eclipse/api/eclipse/calculate" `
  -ContentType "application/json" `
  -Body $body
```

### 3. Using Python with Requests

```python
import requests
import json

url = "http://localhost:8081/satellite-eclipse/api/eclipse/calculate"

payload = {
    "tle": {
      "satelliteName": "IRIDIUM 133",
      "line1": "1 43571U 18061F   25084.51862997  .00000069  00000-0  17697-4 0  9991",
      "line2": "2 43571  86.3994 189.6022 0002036  89.9756 270.1679 14.34217841345968"
    },
    "startDate": "2025-03-25T00:00:00Z",
    "endDate": "2025-03-25T12:00:00Z",
    "stepInSeconds": 60
}

headers = {
    "Content-Type": "application/json"
}

response = requests.post(url, headers=headers, data=json.dumps(payload))

print(response.status_code)
print(response.json())
```

### 4. Using JavaScript with Fetch

```javascript
const url = 'http://localhost:8081/satellite-eclipse/api/eclipse/calculate';

const data = {
    tle: {
      satelliteName: "IRIDIUM 133",
      line1: "1 43571U 18061F   25084.51862997  .00000069  00000-0  17697-4 0  9991",
      line2: "2 43571  86.3994 189.6022 0002036  89.9756 270.1679 14.34217841345968"
    },
    startDate: "2025-03-25T00:00:00Z",
    endDate: "2025-03-25T12:00:00Z",
    stepInSeconds: 60
};

fetch(url, {
  method: 'POST',
  headers: {
    'Content-Type': 'application/json',
  },
  body: JSON.stringify(data),
})
.then(response => response.json())
.then(data => console.log(data))
.catch((error) => console.error('Error:', error));
```

### 5. Using Postman

1. Open Postman.
2. Create a new POST request.
3. Enter the URL: `http://localhost:8081/satellite-eclipse/api/eclipse/calculate`
4. Navigate to the "Body" tab.
5. Select raw and choose JSON as the format.
6. Copy and paste one of the JSON examples above.
7. Click "Send".

## Successful Response Format

A successful calculation returns HTTP `200` with a JSON array of eclipse periods:

```json
[
  {
    "entryTime": "2025-03-25T00:25:35.344Z",
    "exitTime": "2025-03-25T01:00:20.083Z",
    "durationMinutes": 34.74565,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T02:06:02.907Z",
    "exitTime": "2025-03-25T02:40:47.801Z",
    "durationMinutes": 34.74823333333333,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T03:46:30.471Z",
    "exitTime": "2025-03-25T04:21:15.518Z",
    "durationMinutes": 34.75078333333333,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T05:26:58.037Z",
    "exitTime": "2025-03-25T06:01:43.234Z",
    "durationMinutes": 34.753283333333336,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T07:07:25.604Z",
    "exitTime": "2025-03-25T07:42:10.948Z",
    "durationMinutes": 34.75573333333333,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T08:47:53.173Z",
    "exitTime": "2025-03-25T09:22:38.662Z",
    "durationMinutes": 34.75815,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T10:28:20.743Z",
    "exitTime": "2025-03-25T11:03:06.373Z",
    "durationMinutes": 34.7605,
    "eclipseType": "umbra"
  }
]
```

Each object contains `entryTime`, `exitTime`, `durationMinutes`, and `eclipseType`. The API does not return `satellite`, `eclipses`, or `totalEclipseDurationMinutes`.

If an eclipse is already in progress at `startDate` or is still in progress at `endDate`, the corresponding returned endpoint is clipped to the requested calculation window. A clipped endpoint is a window boundary, not necessarily the physical eclipse entry or exit. Eclipse-timing accuracy remains under validation; this example does not establish independently measured eclipse-timing accuracy.

## Where to Find Updated TLE Data

You can obtain up-to-date TLE data for testing from the following sources:

1. **CelesTrak**: [https://celestrak.org/NORAD/elements/](https://celestrak.org/NORAD/elements/)
2. **Space-Track**: [https://www.space-track.org/](https://www.space-track.org/) (requires registration)
3. **N2YO**: [https://www.n2yo.com/](https://www.n2yo.com/)

## Testing Recommendations

1. **Calculation Period**: Choose a period of at least 24 hours to observe multiple eclipse events.
2. **TLE Freshness**: Use TLE data close to the requested calculation period. TLE age can affect orbital predictions; eclipse-timing accuracy for this service remains under validation.
3. **Different Orbital Types**: Test satellites in different orbital categories (LEO, MEO, and GEO) to observe variations in eclipse periods.
4. **Result Validation**: Validate the calculated results by comparing them with other orbital analysis tools, such as STK (Systems Tool Kit) or GMAT (General Mission Analysis Tool).

## Troubleshooting

### Common Issues

1. **HTTP 400 (Bad Request)**: Verify the JSON request format and ensure that the dates follow the ISO 8601 standard.
2. **HTTP 404 (Not Found)**: Verify the API URL and application context path.
3. **HTTP 500 (Internal Server Error)**: Check the server logs for additional details about the error.

### Missing TLE Example

A null `tle` field is a complete, reproducible bad-request example:

```json
{
  "tle": null,
  "startDate": "2022-03-26T00:00:00Z",
  "endDate": "2022-03-26T04:00:00Z",
  "stepInSeconds": 60
}
```

Response: HTTP `400`

```json
{"error":"Le champ tle est requis"}
```

### Reversed-Date Example

```json
{
  "tle": {
    "satelliteName": "IRIDIUM 133",
    "line1": "1 43571U 18061F   25084.51862997  .00000069  00000-0  17697-4 0  9991",
    "line2": "2 43571  86.3994 189.6022 0002036  89.9756 270.1679 14.34217841345968"
  },
  "startDate": "2025-03-25T12:00:00Z",
  "endDate": "2025-03-25T00:00:00Z",
  "stepInSeconds": 60
}
```

Response: HTTP `400`

```json
{"error":"startDate doit précéder endDate"}
```

### Orekit Data-Related Errors

During startup, the service validates the configured data directory, UTC time scale, Earth Orientation Parameters (EOP), and solar ephemerides.

If validation fails:

- Check the server diagnostic messages for the affected file path and component. Correct the dataset configuration or replace the invalid data. Restart the application.
- The default dataset directory is orekit-data-master/. The following configuration parameters are available: `OREKIT_DATA_PATH` or `orekit.data.path` and `OREKIT_DATA_VALIDATION_DATE` or `orekit.data.validation-date`
- For configuration defaults and additional details, refer to [README](../README.en.md#orekit-data).
- The validation date must be covered by the available EOP and ephemeris data. You should also verify that the requested calculation dates fall within the available data coverage.
- Dataset updates must be prepared outside the application. Previously generated approximate fallback files are no longer accepted as substitutes for the official Orekit datasets.

### Debugging Tips

If you encounter any issues, verify the following:

1. Ensure that the server is running.
2. Check that the TLE data is valid.
3. Make sure the requested calculation period is not too long. Try reducing it to 24–48 hours.
4. Check the server logs for error details. Increase the logging level to DEBUG for more detailed information.
5. Verify that the Orekit data files are correctly configured and accessible.

**Note:** The satellite TLE examples in this guide are fixed reference examples and may become outdated over time. For more reliable orbital predictions, obtain current TLE data from a trusted source and use records with epochs close to the requested calculation dates.
