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
import play.api.http.HeaderNames.{AUTHORIZATION, CONTENT_TYPE}
import play.api.http.MimeTypes.JSON
import play.api.http.Status.*
import play.api.libs.json.Json
import play.api.test.Helpers.await
import uk.gov.hmrc.disareturnssubmission.BaseIntegrationSpec
import uk.gov.hmrc.disareturnssubmission.repositories.MonthlyReturnRepository
import uk.gov.hmrc.disareturnssubmission.services.TimeSource

import java.time.Instant
import scala.concurrent.Future

class MonthlyReturnReportingStatusControllerISpec extends BaseIntegrationSpec {

  private val reportingStatusPath        = s"$testServicePath/monthly/$testZReference/reporting-status"
  private val etmpObligationPath         = s"/etmp/check-obligation-status/$testZReference"
  private val closedWindowZReference     = alternateTestZReference
  private val obligationClosedField      = "obligationClosed"
  private val monthlyReturnDeclaredField = "monthlyReturnDeclared"

  override protected def reportingWindowTimeSource: TimeSource = zReference =>
    Future.successful(
      if (zReference == closedWindowZReference) Instant.parse("2026-06-20T12:00:00Z")
      else integrationTestNow
    )

  private lazy val repository = inject[MonthlyReturnRepository]

  private def stubEtmpObligationStatus(
    status: Int = OK,
    obligationAlreadyMet: Boolean = false,
    body: Option[String] = None,
    path: String = etmpObligationPath
  ): Unit =
    stubFor(
      WireMock
        .get(urlEqualTo(path))
        .willReturn(
          aResponse()
            .withStatus(status)
            .withHeader(CONTENT_TYPE, JSON)
            .withBody(body.getOrElse(Json.obj(obligationAlreadyMetFieldName -> obligationAlreadyMet).toString()))
        )
    )

  "GET /monthly/:zReference/reporting-status" should {

    "return 200 OK with the window, period, obligation and declaration status when nothing has been declared" in {
      stubEtmpObligationStatus()

      val result = get(reportingStatusPath)

      result.status                                            shouldBe OK
      (result.json \ reportingWindowOpenFieldName).as[Boolean] shouldBe true
      (result.json \ taxYearFieldName).as[String]              shouldBe testTaxYear
      (result.json \ monthFieldName).as[Int]                   shouldBe testMonth
      (result.json \ obligationClosedField).as[Boolean]        shouldBe false
      (result.json \ monthlyReturnDeclaredField).as[Boolean]   shouldBe false
    }

    "return 200 OK with a closed reporting window and its bounds and reporting period" in {
      stubEtmpObligationStatus(path = s"/etmp/check-obligation-status/$closedWindowZReference")

      val result = get(s"$testServicePath/monthly/$closedWindowZReference/reporting-status")

      result.status                                            shouldBe OK
      (result.json \ reportingWindowOpenFieldName).as[Boolean] shouldBe false
      (result.json \ reportingWindowStartFieldName).as[String] shouldBe juneReportingWindowStart.toString
      (result.json \ reportingWindowEndFieldName).as[String]   shouldBe juneReportingWindowEnd.toString
      (result.json \ taxYearFieldName).as[String]              shouldBe testTaxYear
      (result.json \ monthFieldName).as[Int]                   shouldBe testMonth
      (result.json \ obligationClosedField).as[Boolean]        shouldBe false
      (result.json \ monthlyReturnDeclaredField).as[Boolean]   shouldBe false
    }

    "return obligationClosed true when ETMP reports the obligation as already met" in {
      stubEtmpObligationStatus(obligationAlreadyMet = true)

      val result = get(reportingStatusPath)

      result.status                                     shouldBe OK
      (result.json \ obligationClosedField).as[Boolean] shouldBe true
    }

    "return monthlyReturnDeclared true when the monthly return for the reporting period has been declared" in {
      stubEtmpObligationStatus()
      await(repository.create(testZReference, testTaxYear, testMonth, testSubmissionId, nilReturn = true))
      await(repository.declare(testZReference, testTaxYear, testMonth))

      val result = get(reportingStatusPath)

      result.status                                          shouldBe OK
      (result.json \ monthlyReturnDeclaredField).as[Boolean] shouldBe true
    }

    "not forward the internal auth token to ETMP" in {
      stubEtmpObligationStatus()

      get(reportingStatusPath).status shouldBe OK

      verify(getRequestedFor(urlEqualTo(etmpObligationPath)).withoutHeader(AUTHORIZATION))
    }

    "return 500 Internal Server Error after retrying when ETMP returns a 5xx" in {
      stubEtmpObligationStatus(status = SERVICE_UNAVAILABLE)

      val result = get(reportingStatusPath)

      result.status shouldBe INTERNAL_SERVER_ERROR
      verify(4, getRequestedFor(urlEqualTo(etmpObligationPath)))
    }

    "return 500 Internal Server Error without retrying when ETMP returns a 4xx" in {
      stubEtmpObligationStatus(status = NOT_FOUND)

      val result = get(reportingStatusPath)

      result.status shouldBe INTERNAL_SERVER_ERROR
      verify(1, getRequestedFor(urlEqualTo(etmpObligationPath)))
    }

    "return 500 Internal Server Error when ETMP returns malformed JSON" in {
      stubEtmpObligationStatus(body = Some("""{"obligationAlreadyMet":"""))

      get(reportingStatusPath).status shouldBe INTERNAL_SERVER_ERROR
    }

    "return 500 Internal Server Error when ETMP returns schema-invalid JSON" in {
      stubEtmpObligationStatus(body = Some("""{"unexpected":true}"""))

      get(reportingStatusPath).status shouldBe INTERNAL_SERVER_ERROR
    }

    "return 400 Bad Request when the zReference is invalid" in {
      val result = get(s"$testServicePath/monthly/$invalidTestZReference/reporting-status")

      result.status shouldBe BAD_REQUEST
    }

    "return 401 Unauthorized when no internal auth token is provided" in {
      getWithoutAuthorization(reportingStatusPath).status shouldBe UNAUTHORIZED
    }

    "return 401 Unauthorized when the internal auth token is invalid" in {
      getWithAuthorization(reportingStatusPath, invalidInternalAuthToken).status shouldBe UNAUTHORIZED
    }

    "return 403 Forbidden when the internal auth token does not have permission" in {
      getWithAuthorization(reportingStatusPath, forbiddenInternalAuthToken).status shouldBe FORBIDDEN
    }
  }
}
