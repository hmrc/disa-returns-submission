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

package uk.gov.hmrc.disareturnssubmission.testOnly.controllers

import base.SpecBase
import org.mockito.Mockito.*
import org.scalatest.BeforeAndAfterEach
import play.api.libs.json.Json
import play.api.http.HeaderNames.CONTENT_TYPE
import play.api.http.MimeTypes.JSON
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.disareturnssubmission.testOnly.models.*
import uk.gov.hmrc.disareturnssubmission.testOnly.services.TestOverrideService
import uk.gov.hmrc.disareturnssubmission.validators.RegexZReferenceValidator

import java.time.{Instant, LocalDate}
import scala.concurrent.Future

class TestOnlyOverridesControllerSpec extends SpecBase with BeforeAndAfterEach {

  private val service       = mock[TestOverrideService]
  private val controller    = new TestOnlyOverridesController(
    stubControllerComponents(),
    service,
    new RegexZReferenceValidator
  )
  private val instant       = Instant.parse("2026-05-17T00:00:00Z")
  private val overrideDate  = LocalDate.parse("2026-05-17")
  private val overrideStart = instant.minusSeconds(60)
  private val overrideEnd   = instant.plusSeconds(60)
  private val testOverride  = TestOverride(
    testZReference,
    Some(ClockOverride(overrideDate)),
    Some(ReportingWindowOverride(overrideStart, overrideEnd))
  )

  override protected def beforeEach(): Unit = {
    super.beforeEach()
    reset(service)
  }

  "TestOnlyOverridesController" - {

    "must retain single-reference GET and normalize its reference" in {
      when(service.get(testZReference)).thenReturn(Future.successful(testOverride))

      val result = controller.get(s"  ${testZReference.toLowerCase}  ")(FakeRequest(GET, "/overrides/Z1234"))

      status(result) mustBe OK
      contentAsJson(result) mustBe Json.toJson(testOverride)
    }

    "must normalize, deduplicate and fully replace overrides in bulk" in {
      val zReferences   = Seq(testZReference, alternateTestZReference)
      val rawReferences = Seq(s" $lowercaseTestZReference ", testZReference, alternateTestZReference.toLowerCase)
      val request       = TestOverrideRequest(rawReferences, testOverride.clock, testOverride.reportingWindow)
      when(service.replace(zReferences, request)).thenReturn(Future.unit)

      val result = controller.put()(
        jsonRequest(
          PUT,
          "/overrides",
          Json.obj(
            zReferencesFieldName             -> rawReferences,
            clockOverrideFieldName           -> Json.obj(clockOverrideDateFieldName -> overrideDate.toString),
            reportingWindowOverrideFieldName -> Json.obj(
              reportingWindowOverrideStartFieldName -> overrideStart.toString,
              reportingWindowOverrideEndFieldName   -> overrideEnd.toString
            )
          )
        )
      )

      status(result) mustBe NO_CONTENT
      verify(service).replace(zReferences, request)
    }

    "must reject an invalid reporting window before writing" in {
      val result = controller.put()(
        jsonRequest(
          PUT,
          "/overrides",
          Json.obj(
            zReferencesFieldName             -> Seq(testZReference),
            reportingWindowOverrideFieldName -> Json.obj(
              reportingWindowOverrideStartFieldName -> overrideEnd.toString,
              reportingWindowOverrideEndFieldName   -> overrideStart.toString
            )
          )
        )
      )

      status(result) mustBe BAD_REQUEST
      (contentAsJson(result) \ "message").as[String] mustBe "invalid override request"
      verifyNoInteractions(service)
    }

    "must reject any invalid Z-reference before writing" in {
      val result = controller.put()(
        jsonRequest(PUT, "/overrides", Json.obj(zReferencesFieldName -> Seq(testZReference, "invalid")))
      )

      status(result) mustBe BAD_REQUEST
      (contentAsJson(result) \ "message").as[String] mustBe invalidZReferencesMessage
      verifyNoInteractions(service)
    }

    "must bulk delete normalized and deduplicated references" in {
      val zReferences = Seq(testZReference, alternateTestZReference)
      when(service.delete(zReferences)).thenReturn(Future.unit)

      val result = controller.delete()(
        jsonRequest(
          POST,
          "/overrides/delete",
          Json.obj(zReferencesFieldName -> Seq(lowercaseTestZReference, testZReference, alternateTestZReference))
        )
      )

      status(result) mustBe NO_CONTENT
      verify(service).delete(zReferences)
    }

    "must return 503 when a bulk mutation fails" in {
      when(service.delete(Seq(testZReference))).thenReturn(Future.failed(new RuntimeException("boom")))

      val result = controller.delete()(
        jsonRequest(POST, "/overrides/delete", Json.obj(zReferencesFieldName -> Seq(testZReference)))
      )

      status(result) mustBe SERVICE_UNAVAILABLE
    }
  }

  private def jsonRequest(method: String, path: String, body: play.api.libs.json.JsValue) =
    FakeRequest(method, path).withHeaders(CONTENT_TYPE -> JSON).withBody(body)
}
