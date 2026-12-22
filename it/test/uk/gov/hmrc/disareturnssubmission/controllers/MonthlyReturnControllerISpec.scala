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

import play.api.http.HeaderNames.LOCATION
import play.api.http.Status.*
import play.api.libs.json.*
import play.api.test.Helpers.await
import uk.gov.hmrc.disareturnssubmission.BaseIntegrationSpec
import uk.gov.hmrc.disareturnssubmission.utils.ObjectStoreWireMockStubs
import uk.gov.hmrc.disareturnssubmission.repositories.*
import uk.gov.hmrc.mongo.workitem.ProcessingStatus

class MonthlyReturnControllerISpec extends BaseIntegrationSpec with ObjectStoreWireMockStubs {

  private val submissionIdFieldName      = "submissionId"
  private val submissionDetailsFieldName = "submissionDetails"
  private val invalidNilReturnValue      = "not-a-boolean"
  private val monthlyPath                = s"$testServicePath/monthly/$testZReference/$testTaxYear/$testMonth"
  private val invalidMonthlyPath         =
    s"$testServicePath/monthly/$invalidTestZReference/$invalidTestTaxYear/$invalidTestMonth"
  private val currentMonthPath           = s"$testServicePath/monthly/$testZReference/$testTaxYear/6"

  private val declarationPath             = monthlyPath ++ "/declarations"
  private val submissionPath              = monthlyPath ++ s"/submissions/$testUploadReference"
  private val currentMonthDeclarationPath = currentMonthPath ++ "/declarations"
  private val storedStatus                = "STORED"
  private val pendingSubmissionRequest    = Json.obj(
    nilReturnFieldName            -> false,
    pendingSubmissionIdsFieldName -> Json.arr(testUploadReference)
  )

  "POST /monthly/:zReference/:taxYear/:month" should {

    "return 201 Created when the monthly return is created successfully" in {
      val result       = postJson(monthlyPath, nilReturnFalseRequest)
      val submissionId = (result.json \ submissionIdFieldName).as[String]

      result.status                                              shouldBe CREATED
      result.header(LOCATION)                                    shouldBe Some(monthlyPath)
      (get(monthlyPath).json \ submissionIdFieldName).as[String] shouldBe submissionId
    }

    "return 400 Bad Request when the create payload is invalid" in {
      val result = postJson(monthlyPath, Json.obj(nilReturnFieldName -> invalidNilReturnValue))

      result.status shouldBe BAD_REQUEST
    }

    "return 400 Bad Request when path parameters are invalid" in {
      val result = postJson(invalidMonthlyPath, nilReturnFalseRequest)

      result.status shouldBe BAD_REQUEST
    }

    "return 409 Conflict when the monthly return was already created successfully" in {
      val created = postJson(monthlyPath, nilReturnFalseRequest)
      created.status shouldBe CREATED
      val createdSubmissionId = (created.json \ submissionIdFieldName).as[String]

      val result = postJson(monthlyPath, nilReturnFalseRequest)

      result.status                                              shouldBe CONFLICT
      (result.json \ submissionIdFieldName).as[String]           shouldBe createdSubmissionId
      (get(monthlyPath).json \ submissionIdFieldName).as[String] shouldBe createdSubmissionId
    }

    "return 422 UnprocessableEntity when the monthly return is not for the previous monthly period" in {
      val result = postJson(currentMonthPath, nilReturnFalseRequest)

      result.status shouldBe UNPROCESSABLE_ENTITY
      result.json   shouldBe Json.obj(
        "code"    -> declarationPeriodClosedCode,
        "message" -> "It is not possible to create a monthly return outside its declaration period"
      )
    }

    "return 401 Unauthorized when no internal auth token is provided" in {
      val result = postJsonWithoutAuthorization(monthlyPath, nilReturnFalseRequest)

      result.status shouldBe UNAUTHORIZED
    }

    "return 401 Unauthorized when the internal auth token is invalid" in {
      val result = postJsonWithAuthorization(monthlyPath, nilReturnFalseRequest, invalidInternalAuthToken)

      result.status shouldBe UNAUTHORIZED
    }

    "return 403 Forbidden when the internal auth token does not have permission" in {
      val result = postJsonWithAuthorization(monthlyPath, nilReturnFalseRequest, forbiddenInternalAuthToken)

      result.status shouldBe FORBIDDEN
    }
  }

  "GET /monthly/:zReference/:taxYear/:month" should {
    "return 200 OK when the monthly return exists" in {
      postJson(monthlyPath, nilReturnFalseRequest).status shouldBe CREATED
      val result = get(monthlyPath)

      result.status shouldBe OK
    }

    "return 404 NotFound when the monthly return doesn't exists" in {
      val result = get(monthlyPath)

      result.status shouldBe NOT_FOUND
    }

    "return 401 Unauthorized when no internal auth token is provided" in {
      val result = getWithoutAuthorization(monthlyPath)

      result.status shouldBe UNAUTHORIZED
    }

    "return 401 Unauthorized when the internal auth token is invalid" in {
      val result = getWithAuthorization(monthlyPath, invalidInternalAuthToken)

      result.status shouldBe UNAUTHORIZED
    }

    "return 403 Forbidden when the internal auth token does not have permission" in {
      val result = getWithAuthorization(monthlyPath, forbiddenInternalAuthToken)

      result.status shouldBe FORBIDDEN
    }
  }

  "POST /monthly/:zReference/:taxYear/:month/declarations" should {

    "return 200 Ok when the monthly return is declared successfully" in {
      postJson(monthlyPath, nilReturnFalseRequest).status shouldBe CREATED
      val result = postJson(declarationPath, nilReturnFalseRequest)

      result.status shouldBe OK
      val workItem = await(inject[MonthlyReturnDeclarationWorkItemRepository].collection.find().headOption()).get
      workItem.item.zReference shouldBe testZReference
      workItem.item.taxYear    shouldBe testTaxYear
      workItem.item.month      shouldBe testMonth
      workItem.status          shouldBe ProcessingStatus.ToDo
    }

    "create one CREATED submission per distinct pending ID when declaring" in {
      postJson(monthlyPath, nilReturnFalseRequest).status shouldBe CREATED
      val result = postJson(
        declarationPath,
        Json.obj(
          nilReturnFieldName            -> false,
          pendingSubmissionIdsFieldName -> Json.arr(
            testUploadReference,
            testUploadReference,
            secondSubmissionReference
          )
        )
      )

      result.status shouldBe OK
      val submissions = (get(monthlyPath).json \ submissionsFieldName).as[Seq[JsValue]]
      submissions.map(submission =>
        (submission \ submissionReferenceFieldName).as[String]
      ) should contain theSameElementsAs Seq(
        testUploadReference,
        secondSubmissionReference
      )
      submissions.foreach { submission =>
        (submission \ "status").as[String]                 shouldBe "CREATED"
        (submission \ submissionDetailsFieldName).toOption shouldBe None
      }
    }

    "create and declare a nil return when none was created beforehand" in {
      val result = postJson(declarationPath, Json.obj(nilReturnFieldName -> true))

      result.status shouldBe OK
      val monthlyReturn = get(monthlyPath)
      monthlyReturn.status                                                                         shouldBe OK
      (monthlyReturn.json \ nilReturnFieldName).as[Boolean]                                        shouldBe true
      (monthlyReturn.json \ declaredOnFieldName).toOption                                            should not be empty
      (monthlyReturn.json \ submissionsFieldName).as[Seq[JsValue]]                                 shouldBe empty
      await(inject[MonthlyReturnDeclarationWorkItemRepository].collection.countDocuments().head()) shouldBe 1L
    }

    "return 400 Bad Request when the declaration payload is invalid" in {
      val result = postJson(declarationPath, Json.obj(nilReturnFieldName -> invalidNilReturnValue))

      result.status shouldBe BAD_REQUEST
    }

    "return 400 BadRequest when pending submission IDs are supplied for a nil return" in {
      val result = postJson(
        declarationPath,
        Json.obj(
          "nilReturn"                   -> true,
          pendingSubmissionIdsFieldName -> Json.arr(testUploadReference)
        )
      )

      result.status shouldBe BAD_REQUEST
    }

    "return 422 UnprocessableEntity when the monthly return was already declared" in {
      postJson(monthlyPath, nilReturnFalseRequest).status     shouldBe CREATED
      postJson(declarationPath, nilReturnFalseRequest).status shouldBe OK
      val result = postJson(declarationPath, nilReturnFalseRequest)

      result.status                                                                                shouldBe UNPROCESSABLE_ENTITY
      result.json                                                                                  shouldBe Json.obj(
        "code"    -> monthlyReturnAlreadyDeclaredCode,
        "message" -> monthlyReturnAlreadyDeclaredMessage
      )
      await(inject[MonthlyReturnDeclarationWorkItemRepository].collection.countDocuments().head()) shouldBe 1L
    }

    "return 404 NotFound when the monthly return wasn't previously created" in {

      val result = postJson(declarationPath, nilReturnFalseRequest)

      result.status shouldBe NOT_FOUND
    }

    "return 422 UnprocessableEntity when the monthly return is not for the previous monthly period" in {
      val result = postJson(currentMonthDeclarationPath, nilReturnFalseRequest)

      result.status shouldBe UNPROCESSABLE_ENTITY
      result.json   shouldBe Json.obj(
        "code"    -> declarationPeriodClosedCode,
        "message" -> declarationPeriodClosedMessage
      )
    }

    "return 401 Unauthorized when no internal auth token is provided" in {
      val result = postJsonWithoutAuthorization(declarationPath, nilReturnFalseRequest)

      result.status shouldBe UNAUTHORIZED
    }

    "return 401 Unauthorized when the internal auth token is invalid" in {
      val result = postJsonWithAuthorization(declarationPath, nilReturnFalseRequest, invalidInternalAuthToken)

      result.status shouldBe UNAUTHORIZED
    }

    "return 403 Forbidden when the internal auth token does not have permission" in {
      val result =
        postJsonWithAuthorization(declarationPath, nilReturnFalseRequest, forbiddenInternalAuthToken)

      result.status shouldBe FORBIDDEN
    }
  }

  "PUT /monthly/:zReference/:taxYear/:month/submissions/:submissionId" should {

    "create a missing submission with STORED status" in {

      postJson(monthlyPath, nilReturnFalseRequest)

      stubObjectStorePut()

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status shouldBe OK
      val submissions = (get(monthlyPath).json \ submissionsFieldName).as[Seq[JsValue]]
      submissions.size                                                                     shouldBe 1
      (submissions.head \ submissionReferenceFieldName).as[String]                         shouldBe testUploadReference
      (submissions.head \ "status").as[String]                                             shouldBe storedStatus
      (submissions.head \ submissionDetailsFieldName \ "objectStoreFileLocation").as[String] should not be empty
      (submissions.head \ submissionDetailsFieldName \ "numberOfEntries").as[Long]         shouldBe testNumberOfEntries
      val workItem = await(inject[MonthlyReturnSubmissionWorkItemRepository].collection.find().headOption()).get
      workItem.item.reference shouldBe testUploadReference
      workItem.status         shouldBe ProcessingStatus.ToDo
    }

    "update an existing CREATED submission to STORED after declaration" in {
      postJson(monthlyPath, nilReturnFalseRequest).status shouldBe CREATED
      postJson(
        declarationPath,
        pendingSubmissionRequest
      ).status                                            shouldBe OK
      stubObjectStorePut()

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status shouldBe OK
      val submission = (get(monthlyPath).json \ submissionsFieldName).as[Seq[JsValue]].head
      (submission \ "status").as[String]               shouldBe storedStatus
      (submission \ submissionDetailsFieldName).toOption should not be empty
    }

    "return 409 Conflict when the submission is already STORED" in {
      postJson(monthlyPath, nilReturnFalseRequest).status               shouldBe CREATED
      stubObjectStorePut()
      putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE).status shouldBe OK

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status                   shouldBe CONFLICT
      (result.json \ "code").toOption shouldBe None
    }

    "return 409 Conflict with the already declared code when a new submission arrives after declaration" in {
      postJson(monthlyPath, nilReturnFalseRequest).status     shouldBe CREATED
      postJson(declarationPath, nilReturnFalseRequest).status shouldBe OK
      stubObjectStorePut()

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status shouldBe CONFLICT
      result.json   shouldBe Json.obj(
        "code"    -> monthlyReturnAlreadyDeclaredCode,
        "message" -> monthlyReturnAlreadyDeclaredMessage
      )
    }

    "return 503 ServiceUnavailable when the object-store upload fails" in {

      postJson(monthlyPath, nilReturnFalseRequest)

      stubObjectStorePutInternalServerError()

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status shouldBe SERVICE_UNAVAILABLE
    }

    "return 404 NotFound when the monthly return couldn't be found" in {

      stubObjectStorePut()

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status shouldBe NOT_FOUND
    }

    "return 400 BadRequest when the body is empty" in {

      postJson(monthlyPath, nilReturnFalseRequest)

      stubObjectStorePut()

      val result = putString(submissionPath, "", NDJSON_MIME_TYPE)

      result.status shouldBe BAD_REQUEST
    }

    "return 415 UnsupportedMediaType for the wrong content type" in {
      postJson(monthlyPath, nilReturnFalseRequest).status shouldBe CREATED

      val result = putString(submissionPath, ndjsonContent, "text/plain")

      result.status                                                                               shouldBe UNSUPPORTED_MEDIA_TYPE
      result.json                                                                                 shouldBe Json.obj("ERROR" -> invalidSubmissionContentTypeMessage)
      objectStorePutRequestCount                                                                  shouldBe 0
      await(inject[MonthlyReturnSubmissionWorkItemRepository].collection.countDocuments().head()) shouldBe 0L
      (get(monthlyPath).json \ submissionsFieldName).as[Seq[JsValue]]                             shouldBe empty
    }

    "return 409 Conflict when uploading to an undeclared nil return" in {
      postJson(monthlyPath, Json.obj(nilReturnFieldName -> true)).status shouldBe CREATED

      val result = putString(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status                                                                               shouldBe CONFLICT
      result.json                                                                                 shouldBe Json.obj(
        "ERROR" -> "Submission has already been stored or the monthly return cannot accept it"
      )
      objectStorePutRequestCount                                                                  shouldBe 0
      await(inject[MonthlyReturnSubmissionWorkItemRepository].collection.countDocuments().head()) shouldBe 0L
      (get(monthlyPath).json \ submissionsFieldName).as[Seq[JsValue]]                             shouldBe empty
    }

    "return 401 Unauthorized when no internal auth token is provided" in {
      val result = putStringWithoutAuthorization(submissionPath, ndjsonContent, NDJSON_MIME_TYPE)

      result.status shouldBe UNAUTHORIZED
    }

    "return 401 Unauthorized when the internal auth token is invalid" in {
      val result =
        putStringWithAuthorization(submissionPath, ndjsonContent, NDJSON_MIME_TYPE, invalidInternalAuthToken)

      result.status shouldBe UNAUTHORIZED
    }

    "return 403 Forbidden when the internal auth token does not have permission" in {
      val result =
        putStringWithAuthorization(submissionPath, ndjsonContent, NDJSON_MIME_TYPE, forbiddenInternalAuthToken)

      result.status shouldBe FORBIDDEN
    }
  }
}
