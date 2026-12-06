package io.github.seijikohara.femto.testfixtures

// MET Norway locationforecast bodies for the weather API and repository tests.

internal const val MET_SINGLE_ENTRY_BODY = """
    {
      "properties": {
        "timeseries": [
          {
            "time": "2026-05-01T11:00:00Z",
            "data": {
              "instant": {
                "details": {
                  "air_temperature": 18.5,
                  "wind_speed": 3.5,
                  "relative_humidity": 60.0,
                  "ultraviolet_index_clear_sky": 4.5
                }
              },
              "next_1_hours": { "summary": { "symbol_code": "clearsky_day" } }
            }
          }
        ]
      }
    }
"""

// Three local days (UTC in tests). Day 1 starts at the current hour (05:00)
// with six hourly entries, a midday entry and a 22:00 hourly entry; days 2
// and 3 add three more hourly entries alongside their own midday entries.
// The hourly slice takes all ten hourly entries (within the 24-cap), and
// daily aggregation reduces each day to max/min temp and the symbol of the
// entry nearest local noon.
internal const val MET_THREE_DAY_BODY = """
    {
      "properties": {
        "timeseries": [
          { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 16.0, "wind_speed": 3.5, "wind_from_direction": 225.0, "relative_humidity": 60.0, "ultraviolet_index_clear_sky": 4.5 } }, "next_1_hours": { "summary": { "symbol_code": "clearsky_day" }, "details": { "precipitation_amount": 0.0 } } } },
          { "time": "2026-05-01T06:00:00Z", "data": { "instant": { "details": { "air_temperature": 17.5 } }, "next_1_hours": { "summary": { "symbol_code": "clearsky_day" } } } },
          { "time": "2026-05-01T07:00:00Z", "data": { "instant": { "details": { "air_temperature": 19.0 } }, "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
          { "time": "2026-05-01T08:00:00Z", "data": { "instant": { "details": { "air_temperature": 20.0 } }, "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
          { "time": "2026-05-01T09:00:00Z", "data": { "instant": { "details": { "air_temperature": 21.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" } } } },
          { "time": "2026-05-01T10:00:00Z", "data": { "instant": { "details": { "air_temperature": 21.5 } }, "next_1_hours": { "summary": { "symbol_code": "lightrain" }, "details": { "precipitation_amount": 0.8, "probability_of_precipitation": 64.4 } } } },
          { "time": "2026-05-01T12:00:00Z", "data": { "instant": { "details": { "air_temperature": 22.0 } }, "next_6_hours": { "summary": { "symbol_code": "rain" }, "details": { "precipitation_amount": 3.0, "probability_of_precipitation": 71.0 } } } },
          { "time": "2026-05-01T22:00:00Z", "data": { "instant": { "details": { "air_temperature": 18.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" }, "details": { "probability_of_precipitation": 5.0 } }, "next_6_hours": { "summary": { "symbol_code": "heavyrain" }, "details": { "probability_of_precipitation": 90.0 } } } },
          { "time": "2026-05-02T06:00:00Z", "data": { "instant": { "details": { "air_temperature": 14.0 } }, "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
          { "time": "2026-05-02T12:00:00Z", "data": { "instant": { "details": { "air_temperature": 23.0 } }, "next_6_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
          { "time": "2026-05-02T18:00:00Z", "data": { "instant": { "details": { "air_temperature": 15.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" } } } },
          { "time": "2026-05-03T06:00:00Z", "data": { "instant": { "details": { "air_temperature": 13.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" } } } },
          { "time": "2026-05-03T12:00:00Z", "data": { "instant": { "details": { "air_temperature": 21.0 } }, "next_6_hours": { "summary": { "symbol_code": "lightrainshowers_day" }, "details": { "probability_of_precipitation": 55.0, "air_temperature_max": 25.0, "air_temperature_min": 10.0 } } } }
        ]
      }
    }
"""

// The current entry carries a 1-hour block (probability 17.4, to check
// rounding, and amount 0.4) AND a 6-hour block (90 and 3.0). Only the
// 1-hour values answer "the hour ahead", so the snapshot must take 17 and
// 0.4 and ignore 90 and 3.0.
internal const val MET_CURRENT_PRECIP_BODY = """
    {
      "properties": {
        "timeseries": [
          { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 12.0 } }, "next_1_hours": { "summary": { "symbol_code": "rain" }, "details": { "precipitation_amount": 0.4, "probability_of_precipitation": 17.4 } }, "next_6_hours": { "summary": { "symbol_code": "rain" }, "details": { "precipitation_amount": 3.0, "probability_of_precipitation": 90.0 } } } }
        ]
      }
    }
"""

// A readable current entry beside an hourly entry whose time lies past
// the last year a local date can hold.
internal const val MET_OUT_OF_RANGE_TIME_BODY = """
    {
      "properties": {
        "timeseries": [
          { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 12.0 } }, "next_1_hours": { "summary": { "symbol_code": "rain" } } } },
          { "time": "+1000000000-01-01T00:00:00Z", "data": { "instant": { "details": { "air_temperature": 13.0 } }, "next_1_hours": { "summary": { "symbol_code": "rain" } } } }
        ]
      }
    }
"""

// A single entry carrying only air_temperature and a symbol, every other
// instant field absent.
internal const val MET_CURRENT_MINIMAL_BODY = """
    {
      "properties": {
        "timeseries": [
          { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 18.5 } }, "next_1_hours": { "summary": { "symbol_code": "clearsky_day" } } } }
        ]
      }
    }
"""
