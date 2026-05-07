# Download Endpoint Documentation

This document explains the benchmark file download endpoint: what request it expects, how it finds files, how it builds the response, and how clients should read the multipart response.

## Endpoint

```http
GET /api/files/download?longName={benchmarkName}&uploadDate={yyyy-MM-dd}
```

The endpoint streams a `multipart/mixed` response. The first part is always a JSON status summary. After the JSON part, each available file is streamed as a separate attachment part.

## Request

### Query Parameters

| Parameter | Required | Format | Description |
| --- | --- | --- | --- |
| `longName` | Yes | String | Benchmark long name as stored in `tb_mst_products.long_name`. Example: `MM Swap Rates`, `REFERENCE RATE`. |
| `uploadDate` | Yes | ISO date, `yyyy-MM-dd` | Requested business/upload date. Example: `2026-02-27`. |

### Example Request

```http
GET /api/files/download?longName=MM%20Swap%20Rates&uploadDate=2026-02-27
```

### Date Parsing

`uploadDate` must be sent in ISO date format:

```text
yyyy-MM-dd
```

Valid:

```text
2026-02-27
2026-03-24
```

Invalid:

```text
27-02-2026
27-Feb-26
20260227
```

## High-Level Flow

When the endpoint receives a request:

1. The controller accepts `longName` and `uploadDate`.
2. The file service queries the database for file configuration.
3. The query fetches:
   - `benchmark_file_name`
   - `base_data_location`
4. The file service expands and normalizes configured file names where needed.
5. Duplicate configured requests for the same file location are skipped.
6. For each configured file name, the service searches the configured folder.
7. It selects the latest modified matching file for the requested date.
8. It builds a JSON status response.
9. It streams the JSON response first.
10. It streams each available file as an attachment after the JSON part.

## Database Configuration Used

The endpoint does not accept file names or folder locations directly from the request. It derives them from database configuration.

For the given `longName`, the service looks up process configuration values:

| Config Key | Purpose |
| --- | --- |
| `benchmark_file_name` | Configured file prefix or configured file name value used for matching files. |
| `base_data_location` | Folder where files are searched. |

The lookup is based on product/process mapping for the supplied benchmark long name.

## File Matching Rules

The service searches only regular files inside the configured folder.

For each configured file name:

1. If the configured file name contains an extension, the actual file must have the same extension.
2. The actual file base name must start with the configured file name base.
3. The remaining part of the actual file name must contain a date immediately after optional separators.
4. The extracted date must equal the requested `uploadDate`.
5. If multiple matching files exist, the latest modified file is selected.

### Supported Date Patterns In Actual File Names

The service can extract dates in these leading formats after the configured prefix:

| Pattern Example | Meaning |
| --- | --- |
| `27-Feb-26` | `dd-MMM-yy` |
| `27-Feb-2026` | `dd-MMM-yyyy` |
| `27_02_2026` | `dd_MM_yyyy` |
| `27_02_26` | `dd_MM_yy` |
| `27Feb26` | `ddMMMyy` |
| `27Feb2026` | `ddMMMyyyy` |
| `20260227` | `yyyyMMdd` |
| `27022026` | `ddMMyyyy` |

Separators before the date are allowed:

```text
_
-
```

For example, for configured name `MM_SWAP_WORKING_FILE`, these can match `uploadDate=2026-02-27`:

```text
MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx
MM_SWAP_WORKING_FILE-27-Feb-26.xlsx
```

## Special Benchmark Handling

### Reference Rate

For `longName=REFERENCE RATE`, configured file names may contain multiple file names joined by hyphen (`-`).

Example configured DB value:

```text
BGN_USDAED_INPUT-BGN_USDIDR_INPUT
```

The service treats this as two separate requested files:

```text
BGN_USDAED_INPUT
BGN_USDIDR_INPUT
```

This special split is applied only for `REFERENCE RATE`. Other benchmarks do not split configured names on hyphen, because some normal file names may contain hyphens.

### MM Swap Rates

For `longName=MM Swap Rates`, the DB configured file name can be:

```text
MM_SWAP_WORKING
```

But the actual file name in the folder starts with:

```text
MM_SWAP_WORKING_FILE
```

The service keeps the response field `configuredFileName` as the DB value:

```json
"configuredFileName": "MM_SWAP_WORKING"
```

But internally it searches using:

```text
MM_SWAP_WORKING_FILE
```

This lets files like the following match correctly:

```text
MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx
```

### Duplicate Configurations

If the DB returns the same configured file name for the same file location more than once, the service processes it only once.

This prevents duplicate response entries and duplicate file attachments when there is only one physical file in the folder.

Duplicate key:

```text
base_data_location + benchmark_file_name
```

Example:

If the DB returns two rows with:

```text
fileLocation = D:\3cortex\monitoring_folder\FBIL_DEV\inbound\MMSwapRates\Basedata\
fileName     = MM_SWAP_WORKING
```

The response will contain only one status entry and one file attachment.

## Response

### HTTP Headers

The endpoint returns:

```http
Content-Type: multipart/mixed; boundary=files-{uuid}
Content-Disposition: inline
```

The exact boundary value is generated for each request.

Example:

```http
Content-Type: multipart/mixed; boundary=files-6f3fef46-9d43-4cf6-9364-a0bb822d061c
```

## Multipart Response Structure

The response contains:

1. JSON status part
2. Zero or more file attachment parts
3. Closing multipart boundary

### Part 1: JSON Status

The first part is always JSON.

Headers:

```http
Content-Type: application/json
Content-Disposition: inline; name="status"
```

Body:

```json
{
  "longName": "MM Swap Rates",
  "uploadDate": "2026-02-27",
  "totalRequested": 1,
  "totalAvailable": 1,
  "files": [
    {
      "configuredFileName": "MM_SWAP_WORKING",
      "fileLocation": "D:\\3cortex\\monitoring_folder\\FBIL_DEV\\inbound\\MMSwapRates\\Basedata\\",
      "status": "AVAILABLE",
      "matchedFileName": "MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx",
      "lastModified": 1773051136216,
      "fileSize": 66476,
      "message": "Latest modified file selected for requested date"
    }
  ]
}
```

### Part 2 and Later: File Attachments

For every available file, the endpoint adds one attachment part.

Headers:

```http
Content-Type: {detected-content-type}
Content-Disposition: attachment; filename="{actual-file-name}"
```

Example:

```http
Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet
Content-Disposition: attachment; filename="MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx"
```

The body of the part is the raw file content.

If the content type cannot be detected, the service uses:

```http
application/octet-stream
```

## JSON Status Fields

### Root Fields

| Field | Type | Description |
| --- | --- | --- |
| `longName` | String | Benchmark long name from the request. |
| `uploadDate` | String date | Requested upload date. |
| `totalRequested` | Number | Number of unique configured file requests processed after benchmark-specific expansion and duplicate removal. |
| `totalAvailable` | Number | Number of requested files that were found. |
| `files` | Array | Per-file status details. |

### `files[]` Fields

| Field | Type | Description |
| --- | --- | --- |
| `configuredFileName` | String | Configured file name from DB, after any benchmark-specific splitting. |
| `fileLocation` | String | Folder path from DB where the service searched for files. |
| `status` | String | `AVAILABLE` or `UNAVAILABLE`. |
| `matchedFileName` | String or `null` | Actual file selected from the folder. `null` when unavailable. |
| `lastModified` | Number or `null` | File last modified timestamp in milliseconds since epoch. `null` when unavailable. |
| `fileSize` | Number or `null` | File size in bytes. `null` when unavailable. |
| `message` | String | Human-readable status message. |

## Status Values

### `AVAILABLE`

A file was found for the configured file name and requested date.

For `AVAILABLE`:

```text
matchedFileName is populated
lastModified is populated
fileSize is populated
```

The file is also included as an attachment in the multipart response.

### `UNAVAILABLE`

A file was not found or could not be searched.

For `UNAVAILABLE`:

```text
matchedFileName = null
lastModified = null
fileSize = null
```

No file attachment is added for that item.

Possible messages:

| Message | Meaning |
| --- | --- |
| `File location is not configured` | The DB configuration did not provide a usable folder path. |
| `Configured directory does not exist` | The configured folder path does not exist or is not a directory. |
| `No file available for the requested date` | The folder exists, but no matching file was found for the requested date. |
| `Latest modified file selected for requested date` | File was found and selected. |

## Example: MM Swap Rates Available

Request:

```http
GET /api/files/download?longName=MM%20Swap%20Rates&uploadDate=2026-02-27
```

Actual file in folder:

```text
MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx
```

JSON status part:

```json
{
  "longName": "MM Swap Rates",
  "uploadDate": "2026-02-27",
  "totalRequested": 1,
  "totalAvailable": 1,
  "files": [
    {
      "configuredFileName": "MM_SWAP_WORKING",
      "fileLocation": "D:\\3cortex\\monitoring_folder\\FBIL_DEV\\inbound\\MMSwapRates\\Basedata\\",
      "status": "AVAILABLE",
      "matchedFileName": "MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx",
      "lastModified": 1773051136216,
      "fileSize": 66476,
      "message": "Latest modified file selected for requested date"
    }
  ]
}
```

The response also includes one attachment part for:

```text
MM_SWAP_WORKING_FILE_27-Feb-26_177219562345620260310143213512.xlsx
```

## Example: Reference Rate With Multiple Configured Names

Request:

```http
GET /api/files/download?longName=REFERENCE%20RATE&uploadDate=2026-03-24
```

Configured DB value:

```text
BGN_USDAED_INPUT-BGN_USDIDR_INPUT
```

The service processes it as:

```text
BGN_USDAED_INPUT
BGN_USDIDR_INPUT
```

Example JSON status:

```json
{
  "longName": "REFERENCE RATE",
  "uploadDate": "2026-03-24",
  "totalRequested": 2,
  "totalAvailable": 2,
  "files": [
    {
      "configuredFileName": "BGN_USDAED_INPUT",
      "fileLocation": "D:\\3cortex\\monitoring_folder\\FBIL_DEV\\inbound\\RefRates\\Basedata\\",
      "status": "AVAILABLE",
      "matchedFileName": "BGN_USDAED_INPUT_24_03_202620260324133709802.csv",
      "lastModified": 1773051136216,
      "fileSize": 1234,
      "message": "Latest modified file selected for requested date"
    },
    {
      "configuredFileName": "BGN_USDIDR_INPUT",
      "fileLocation": "D:\\3cortex\\monitoring_folder\\FBIL_DEV\\inbound\\RefRates\\Basedata\\",
      "status": "AVAILABLE",
      "matchedFileName": "BGN_USDIDR_INPUT_24_03_202620260324133732162.csv",
      "lastModified": 1773051136216,
      "fileSize": 1234,
      "message": "Latest modified file selected for requested date"
    }
  ]
}
```

The response also includes one attachment part for each available file.

## Example: File Unavailable

Request:

```http
GET /api/files/download?longName=REFERENCE%20RATE&uploadDate=2026-03-24
```

If no matching file exists:

```json
{
  "longName": "REFERENCE RATE",
  "uploadDate": "2026-03-24",
  "totalRequested": 1,
  "totalAvailable": 0,
  "files": [
    {
      "configuredFileName": "REUTERS_INPUT",
      "fileLocation": "D:\\3cortex\\monitoring_folder\\FBIL_DEV\\inbound\\RefRates\\Basedata\\",
      "status": "UNAVAILABLE",
      "matchedFileName": null,
      "lastModified": null,
      "fileSize": null,
      "message": "No file available for the requested date"
    }
  ]
}
```

In this case, the multipart response contains the JSON status part but no attachment for that unavailable file.

## Client Handling Guidance

Clients should not assume the entire response is a single ZIP file. The API response is `multipart/mixed`.

Recommended client behavior:

1. Read the first multipart part named `status`.
2. Parse it as JSON.
3. Check `totalAvailable` and each `files[]` item.
4. Save each later attachment part using the filename from its `Content-Disposition` header.
5. Treat unavailable file entries as status information only; no attachment will exist for those entries.

## Important Notes

- The endpoint returns HTTP `200 OK` even when some or all files are unavailable, as long as the request itself is valid and handled.
- File availability is communicated inside the JSON status part.
- `totalRequested` is based on unique file requests after special benchmark handling.
- `totalAvailable` is the count of status entries marked `AVAILABLE`.
- Only files with dates matching `uploadDate` are selected.
- If multiple files match the same configured file name and date, the latest modified file is selected.
- The response includes actual file bytes only for entries marked `AVAILABLE`.
- Duplicate DB configuration rows for the same file location and file name are processed once.
