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

package base

import play.api.libs.Files as PlayFiles
import play.api.libs.Files.SingletonTemporaryFileCreator
import play.api.libs.json.*
import uk.gov.hmrc.disareturnssubmission.models.monthly.*
import uk.gov.hmrc.objectstore.client.Md5Hash

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.time.Instant
import java.util.UUID

trait TestConstants {

  protected val NDJSON_MIME_TYPE = "application/x-ndjson"

  protected val testServicePath        = "/disa-returns-submission"
  protected val validInternalAuthToken = "valid-internal-auth-token-disa-returns-backend"
  protected val npsBearerToken         = "nps-stub-token"

  protected val testZReference          = "Z1234"
  protected val lowercaseTestZReference = "z1234"
  protected val alternateTestZReference = "Z5678"
  protected val anotherTestZReference   = "Z9012"
  protected val invalidTestZReference   = "1234"

  protected val testTaxYear                = "2026-27"
  protected val yearOnlyTestTaxYear        = "2026"
  protected val invalidTestTaxYear: String = yearOnlyTestTaxYear

  protected val testMonth        = 5
  protected val invalidTestMonth = 13

  protected val testSubmissionId: UUID = UUID.randomUUID()

  protected val testUploadReference: String = UUID.randomUUID().toString
  protected val secondSubmissionReference   = "second-reference"

  protected val testExistingUpdatedOn: Instant = Instant.parse("2026-05-17T11:00:00Z")
  protected val testCreatedOn: Instant         = Instant.parse("2026-05-17T12:00:00Z")

  protected val juneReportingWindowStart: Instant = Instant.parse("2026-06-06T00:00:00Z")
  protected val juneReportingWindowEnd: Instant   = Instant.parse("2026-06-19T23:59:59Z")

  protected val zReferenceFieldName           = "zReference"
  protected val zReferencesFieldName          = "zReferences"
  protected val taxYearFieldName              = "taxYear"
  protected val monthFieldName                = "month"
  protected val nilReturnFieldName            = "nilReturn"
  protected val createdOnFieldName            = "createdOn"
  protected val declaredOnFieldName           = "declaredOn"
  protected val npsDeclaredOnFieldName        = "npsDeclaredOn"
  protected val pendingSubmissionIdsFieldName = "pendingSubmissionIds"
  protected val submissionsFieldName          = "submissions"
  protected val submissionReferenceFieldName  = "reference"

  protected val obligationAlreadyMetFieldName = "obligationAlreadyMet"
  protected val obligationsFieldName          = "obligations"
  protected val reportingWindowOpenFieldName  = "reportingWindowOpen"
  protected val reportingWindowStartFieldName = "reportingWindowStart"
  protected val reportingWindowEndFieldName   = "reportingWindowEnd"

  protected val clockOverrideFieldName                = "clock"
  protected val clockOverrideDateFieldName            = "date"
  protected val reportingWindowOverrideFieldName      = "reportingWindow"
  protected val reportingWindowOverrideStartFieldName = "startDate"
  protected val reportingWindowOverrideEndFieldName   = "endDate"

  protected val monthlyReturnAlreadyDeclaredCode    = "MONTHLY_RETURN_ALREADY_DECLARED"
  protected val monthlyReturnAlreadyDeclaredMessage = "This monthly return was already declared"
  protected val declarationPeriodClosedCode         = "DECLARATION_PERIOD_CLOSED"
  protected val declarationPeriodClosedMessage      = "Monthly declaration period is closed."
  protected val invalidSubmissionContentTypeMessage = "Content-Type must be application/x-ndjson"
  protected val invalidZReferencesMessage           = "zReferences must be a non-empty array of valid Z-references"

  protected val testMongoDownMessage = "mongodb down"
  val testMd5Hash: Md5Hash           = Md5Hash("6QE/wgLIe+SOOzAt8Q78Sw==")

  val testFileLength      = 100L
  val testNumberOfEntries = 2L

  protected val ndjsonContent: String =
    """{"accountNumber":"ACC123","nino":"AB123456C","firstName":"Ada","lastName":"Lovelace","dateOfBirth":"1980-01-02","amountTransferredIn":10,"amountTransferredOut":0,"dateOfLastSubscription":"2026-05-01","totalCurrentYearSubscriptionsToDate":20,"marketValueOfAccount":100,"isaType":"CASH","flexibleIsa":true}
      |{"accountNumber":"ACC789","nino":"AB123456C","firstName":"Ada","lastName":"Lovelace","dateOfBirth":"1980-01-02","amountTransferredIn":10,"amountTransferredOut":0,"dateOfLastSubscription":"2026-05-01","totalCurrentYearSubscriptionsToDate":20,"marketValueOfAccount":100,"isaType":"LIFETIME","dateOfFirstSubscription":"2026-04-07","lisaQualifyingAddition":-3,"lisaBonusClaim":4}
      |""".stripMargin

  protected val npsSubmissionJson: JsArray =
    JsArray(
      ndjsonContent.linesIterator
        .map(line =>
          Json.toJson(MonthlyReturnNpsSubmission.fromNdJson(Json.parse(line).as[MonthlyReturnNdJsonSubmission]))
        )
        .toSeq
    )

  protected lazy val testTempFile: PlayFiles.TemporaryFile = {
    val file = SingletonTemporaryFileCreator.create("test", ".ndjson")
    Files.write(file.path, ndjsonContent.getBytes(UTF_8))
    file
  }

  protected val monthlyReturn = MonthlyReturn(
    zReference = testZReference,
    submissionId = testSubmissionId,
    taxYear = testTaxYear,
    month = testMonth,
    createdOn = testExistingUpdatedOn,
    submissions = Nil,
    lastUpdated = testCreatedOn
  )

  protected lazy val fileUploadDetails = MonthlyReturnSubmissionDetails(
    fileName = testUploadReference,
    fileMimeType = NDJSON_MIME_TYPE,
    checksum = testMd5Hash.toString,
    size = testFileLength,
    numberOfEntries = testNumberOfEntries,
    objectStoreFileLocation = Some(testTempFile.toString)
  )
}
