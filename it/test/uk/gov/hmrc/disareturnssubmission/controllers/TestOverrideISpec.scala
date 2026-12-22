/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.disareturnssubmission.controllers

import com.github.tomakehurst.wiremock.client.WireMock
import com.github.tomakehurst.wiremock.client.WireMock.*
import play.api.Application
import play.api.http.Status.*
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.{JsNull, Json}
import uk.gov.hmrc.disareturnssubmission.BaseIntegrationSpec
import uk.gov.hmrc.play.audit.http.connector.DatastreamMetrics

import java.time.{Clock, ZoneOffset}

class TestOverrideISpec extends BaseIntegrationSpec {

  override lazy val app: Application = new GuiceApplicationBuilder()
    .configure(config + ("application.router" -> "testOnlyDoNotUseInAppConf.Routes"))
    .overrides(
      bind[Clock].toInstance(Clock.fixed(integrationTestNow, ZoneOffset.UTC)),
      bind[DatastreamMetrics].toInstance(DatastreamMetrics.disabled)
    )
    .build()

  private val otherZReference = alternateTestZReference
  private val overridesPath   = s"$testServicePath/test-only/overrides"
  private val deletePath      = s"$overridesPath/delete"
  private val overridePath    = s"$overridesPath/$testZReference"
  private val otherPath       = s"$overridesPath/$otherZReference"
  private val statusPath      = s"$testServicePath/monthly/$testZReference/reporting-status"
  private val overrideDate    = "2026-06-20"
  private val replacementDate = "2026-06-18"
  private val overrideStart   = "2026-06-19T23:59:00Z"
  private val overrideEnd     = "2026-06-20T00:01:00Z"

  private def stubEtmpObligationStatus(): Unit =
    stubFor(
      WireMock
        .get(urlEqualTo(s"/etmp/check-obligation-status/$testZReference"))
        .willReturn(okJson(Json.obj(obligationAlreadyMetFieldName -> false).toString()))
    )

  "test override journey" should {

    "bulk replace and expose complete aggregates through single GET" in {
      val result = putJson(
        overridesPath,
        Json.obj(
          zReferencesFieldName             -> Seq(testZReference.toLowerCase, testZReference, otherZReference.toLowerCase),
          clockOverrideFieldName           -> Json.obj(clockOverrideDateFieldName -> overrideDate),
          reportingWindowOverrideFieldName -> Json.obj(
            reportingWindowOverrideStartFieldName -> overrideStart,
            reportingWindowOverrideEndFieldName   -> overrideEnd
          )
        )
      )

      result.status shouldBe NO_CONTENT
      Seq(overridePath, otherPath).foreach { path =>
        val aggregate = get(path).json
        (aggregate \ clockOverrideFieldName \ clockOverrideDateFieldName).as[String] shouldBe overrideDate
        (aggregate \ reportingWindowOverrideFieldName \ reportingWindowOverrideStartFieldName)
          .as[String]                                                                shouldBe overrideStart
      }

      stubEtmpObligationStatus()
      val statusJson = get(statusPath).json
      (statusJson \ reportingWindowOpenFieldName).as[Boolean] shouldBe true
      (statusJson \ reportingWindowStartFieldName).as[String] shouldBe overrideStart
      (statusJson \ reportingWindowEndFieldName).as[String]   shouldBe overrideEnd
      (statusJson \ "resolvedAt").as[String]                  shouldBe "2026-06-20T00:00:00Z"
    }

    "clear omitted fields for every reference during full replacement" in {
      putJson(
        overridesPath,
        Json.obj(
          zReferencesFieldName   -> Seq(testZReference, otherZReference),
          clockOverrideFieldName -> Json.obj(clockOverrideDateFieldName -> replacementDate)
        )
      ).status shouldBe NO_CONTENT

      Seq(overridePath, otherPath).foreach { path =>
        val aggregate = get(path).json
        (aggregate \ clockOverrideFieldName \ clockOverrideDateFieldName).as[String] shouldBe replacementDate
        (aggregate \ reportingWindowOverrideFieldName).get                           shouldBe JsNull
      }
    }

    "bulk delete complete aggregates" in {
      putJson(
        overridesPath,
        Json.obj(
          zReferencesFieldName   -> Seq(testZReference, otherZReference),
          clockOverrideFieldName -> Json.obj(clockOverrideDateFieldName -> overrideDate)
        )
      ).status shouldBe NO_CONTENT

      postJson(
        deletePath,
        Json.obj(zReferencesFieldName -> Seq(testZReference.toLowerCase, otherZReference))
      ).status shouldBe NO_CONTENT

      Seq(overridePath, otherPath).foreach { path =>
        val aggregate = get(path).json
        (aggregate \ clockOverrideFieldName).get           shouldBe JsNull
        (aggregate \ reportingWindowOverrideFieldName).get shouldBe JsNull
      }
    }

    "reject a complete invalid request before replacing any aggregate" in {
      val result = putJson(
        overridesPath,
        Json.obj(
          zReferencesFieldName   -> Seq(testZReference, "invalid"),
          clockOverrideFieldName -> Json.obj(clockOverrideDateFieldName -> overrideDate)
        )
      )

      result.status                                         shouldBe BAD_REQUEST
      (result.json \ "message").as[String]                  shouldBe invalidZReferencesMessage
      (get(overridePath).json \ clockOverrideFieldName).get shouldBe JsNull
    }

    "retain single-reference GET" in {
      get(overridePath).status shouldBe OK
    }
  }
}
