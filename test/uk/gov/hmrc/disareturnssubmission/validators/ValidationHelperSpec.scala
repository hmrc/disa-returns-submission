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

package uk.gov.hmrc.disareturnssubmission.validators

import base.SpecBase

class ValidationHelperSpec extends SpecBase {

  private val validator        = new RegexZReferenceValidator
  private val validationHelper = new ValidationHelper(validator)

  "ZReferenceValidator.isValid" - {

    "must accept uppercase references with four or six digits" in {
      validator.isValid(testZReference) mustBe true
      validator.isValid("Z123456") mustBe true
    }

    "must return false for an invalid zReference" in
      Seq(invalidTestZReference, lowercaseTestZReference, "Z12345", "Z1234567", "Z12345678", null)
        .foreach(reference => validator.isValid(reference) mustBe false)

    "must normalise with Locale-independent uppercase and preserved trimming" in {
      validator.normalise("  z1234  ") mustBe Some("Z1234")
      validator.normalise("  z123456  ") mustBe Some("Z123456")
      validator.normalise("  z12345678  ") mustBe None
      validator.normalise(null) mustBe None
    }
  }

  "TaxYearValidator.isValid" - {

    "must return true for a valid tax year" in {
      TaxYearValidator.isValid(testTaxYear) mustBe true
    }

    "must return false for an invalid tax year" in {
      TaxYearValidator.isValid("2026-28") mustBe false
      TaxYearValidator.isValid(invalidTestTaxYear) mustBe false
      TaxYearValidator.isValid(null) mustBe false
    }
  }

  "MonthValidator.isValid" - {

    "must return true for a valid month" in {
      MonthValidator.isValid(1) mustBe true
      MonthValidator.isValid(12) mustBe true
    }

    "must return false for an invalid month" in {
      MonthValidator.isValid(0) mustBe false
      MonthValidator.isValid(invalidTestMonth) mustBe false
      MonthValidator.isValid(13) mustBe false
    }

  }

  "ValidationHelper.validateParams" - {

    "must normalise valid path parameters" in {
      validationHelper.validateParams(lowercaseTestZReference, testTaxYear, testMonth) mustBe
        Right((testZReference, testTaxYear, testMonth))
      validationHelper.validateParams("z123456", testTaxYear, testMonth) mustBe
        Right(("Z123456", testTaxYear, testMonth))
    }

    "must return all invalid field names" in {
      validationHelper.validateParams(invalidTestZReference, invalidTestTaxYear, invalidTestMonth) mustBe Left(
        s"Invalid monthly return submission fields: [$zReferenceFieldName, $taxYearFieldName, $monthFieldName]"
      )
    }

    "must retain non-trimming validation for monthly path parameters" in {
      validationHelper.validateParams(s" $testZReference ", testTaxYear, testMonth) mustBe Left(
        s"Invalid monthly return submission fields: [$zReferenceFieldName]"
      )
    }
  }
}
