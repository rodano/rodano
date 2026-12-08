<?xml version="1.0" encoding="utf-8"?>
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
	<xsl:output method="html" version="1.1" omit-xml-declaration="yes" encoding="utf-8" indent="yes" />

	<xsl:param name="version" />

	<xsl:template match="testsuites">
		<html>
			<head>
				<meta charset="UTF-8" />
				<title>
					<xsl:value-of select="normalize-space(concat(@name, ' ', $version))" />
				</title>
				<style type="text/css">
					html {
						font-family: 'Roboto', sans-serif;
					}
					h1, h2 {
						margin: 1rem 0;
						padding: 0.25rem;
						border: 1px solid #ddd;
						span {
							margin-left: 2rem;
							font-size: 0.9rem;
						}
					}
					ul {
						list-style-type: none;
						border: 1px solid #ddd;
						padding: 0;
						margin: 0.25rem 0 0 0;
					}
					ul:empty {
						display: none;
					}
					li {
						padding: 0.25rem;
					}
					.status:before {
						display: inline-block;
						width: 1.2em;
						margin-right: 0.25rem;
						font-weight: bold;
						text-align: center;
					}
					.status.success:before {
						content: "✔";
						color: #2e7d32;
					}
					.status.fail:before {
						content: "✘";
						color: #c62828;
					}
					.status.skipped:before {
						content: "!";
						color: #856404;
					}
					.success {
						background-color: #d1eed1;
						border-color: #bfe7bf;
					}
					.fail {
						background-color: #fddfde;
						border-color: #fbc7c6;
					}
					.skipped {
						background-color: #fff3cd;
						border-color: #ffe69c;
					}
					.description {
						margin-left: 1rem;
						font-weight: bold;
					}
					.requirement {
						margin-left: 1rem;
						padding: 0 0.5rem;
						border: 1px solid #9ab;
						border-radius: 5px;
						background-color: #eef3f8;
						font-family: monospace;
						font-size: 0.9rem;
					}
					.failure {
						margin-left: 3rem;
						font-size: 0.9rem;
					}
					pre {
						font-size: 0.8rem;
					}
					table {
						font-size: inherit;
						width: 100%;
						margin: 1rem 0;
						border-collapse: collapse;
						td, th {
							padding: 0.25rem;
							border: 1px solid #ddd;
							text-align: left;
							vertical-align: top;
						}
						ul {
							border: none;
							margin: 0;
						}
						li {
							padding: 0;
						}
					}
				</style>
			</head>
			<body>
				<xsl:variable name="testcases" select="testsuite/testcase" />
				<xsl:variable name="failures" select="count($testcases[failure or error])" />
				<xsl:variable name="skipped" select="count($testcases[skipped])" />
				<xsl:variable name="status">
					<xsl:call-template name="status">
						<xsl:with-param name="testcases" select="$testcases" />
					</xsl:call-template>
				</xsl:variable>
				<xsl:variable name="runTimestamp">
					<xsl:choose>
						<xsl:when test="normalize-space(@timestamp) != ''">
							<xsl:call-template name="format-timestamp" />
						</xsl:when>
						<xsl:otherwise>
							<xsl:for-each select="testsuite[normalize-space(@timestamp) != '']">
								<xsl:sort select="@timestamp" data-type="text" order="ascending" />
								<xsl:if test="position() = 1">
									<xsl:call-template name="format-timestamp" />
								</xsl:if>
							</xsl:for-each>
						</xsl:otherwise>
					</xsl:choose>
				</xsl:variable>
				<h1 class="{$status}">
					Report <xsl:value-of select="@name" />
					<xsl:if test="$version">
						<span><xsl:value-of select="$version" /></span>
					</xsl:if>
					<span><xsl:value-of select="@tests - $failures - $skipped" />/<xsl:value-of select="@tests" /> passed</span>
					<span><xsl:value-of select="$skipped" /> skipped</span>
					<xsl:if test="string($runTimestamp) != ''">
						<span><time id="run-date" datetime="{$runTimestamp}"><xsl:value-of select="$runTimestamp" /></time></span>
					</xsl:if>
					<xsl:if test="@time">
						<span><xsl:value-of select="@time" />s</span>
					</xsl:if>
				</h1>
				<xsl:if test="$testcases/requirement">
					<h2>Requirements</h2>
					<table>
						<tr>
							<th>Requirement</th>
							<th>Tests</th>
						</tr>
						<!-- list each requirement once, using its first occurrence -->
						<xsl:for-each select="$testcases/requirement[not(@name = preceding::requirement/@name)]">
							<xsl:sort select="@name" />
							<xsl:call-template name="requirement">
								<xsl:with-param name="name" select="@name" />
							</xsl:call-template>
						</xsl:for-each>
					</table>
				</xsl:if>
				<xsl:apply-templates select="testsuite" />
			</body>
		</html>
	</xsl:template>

	<xsl:template name="status">
		<xsl:param name="testcases" />
		<xsl:choose>
			<xsl:when test="$testcases[failure or error]">fail</xsl:when>
			<xsl:when test="$testcases[skipped]">skipped</xsl:when>
			<xsl:otherwise>success</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<xsl:template name="format-timestamp">
		<xsl:choose>
			<xsl:when test="substring(@timestamp, 20, 1) = '.' and substring(@timestamp, string-length(@timestamp)) = 'Z'">
				<xsl:value-of select="concat(substring(@timestamp, 1, 19), 'Z')" />
			</xsl:when>
			<xsl:otherwise>
				<xsl:value-of select="@timestamp" />
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<xsl:template name="requirement">
		<xsl:param name="name" />
		<xsl:variable name="testcases" select="/testsuites/testsuite/testcase[requirement/@name = $name]" />
		<xsl:variable name="status">
			<xsl:call-template name="status">
				<xsl:with-param name="testcases" select="$testcases" />
			</xsl:call-template>
		</xsl:variable>
		<xsl:variable name="title">
			<xsl:choose>
				<xsl:when test="$status = 'fail'">Failed</xsl:when>
				<xsl:when test="$status = 'success'">Passed</xsl:when>
				<xsl:when test="count($testcases[skipped]) = count($testcases)">Skipped</xsl:when>
				<xsl:otherwise>Incomplete</xsl:otherwise>
			</xsl:choose>
		</xsl:variable>
		<tr class="{$status}">
			<td><code class="status {$status}" title="{$title}"><xsl:value-of select="$name" /></code></td>
			<td>
				<ul>
					<!-- list the invocations of parameterized and repeated tests once -->
					<xsl:for-each select="$testcases">
						<xsl:variable name="method" select="substring-before(concat(@name, '('), '(')" />
						<xsl:variable name="description" select="string(@description)" />
						<xsl:if test="not(preceding-sibling::testcase[requirement/@name = $name][substring-before(concat(@name, '('), '(') = $method][string(@description) = $description])">
							<li>
								<xsl:value-of select="../@name" /> - <xsl:value-of select="$method" />
								<xsl:if test="@description != ''">: <xsl:value-of select="@description" /></xsl:if>
							</li>
						</xsl:if>
					</xsl:for-each>
				</ul>
			</td>
		</tr>
	</xsl:template>

	<xsl:template match="testsuite">
		<xsl:variable name="status">
			<xsl:call-template name="status">
				<xsl:with-param name="testcases" select="testcase" />
			</xsl:call-template>
		</xsl:variable>
		<h2 class="{$status}">
			<xsl:value-of select="@name" />
			<span><xsl:value-of select="@tests - count(testcase[failure or error]) - count(testcase[skipped])" />/<xsl:value-of select="@tests" /> passed</span>
			<span><xsl:value-of select="count(testcase[skipped])" /> skipped</span>
			<xsl:if test="normalize-space(@timestamp) != ''">
				<xsl:variable name="timestamp"><xsl:call-template name="format-timestamp" /></xsl:variable>
				<span><time datetime="{$timestamp}"><xsl:value-of select="$timestamp" /></time></span>
			</xsl:if>
			<xsl:if test="@time">
				<span><xsl:value-of select="@time" />s</span>
			</xsl:if>
		</h2>
		<ul>
			<xsl:apply-templates select="testcase" />
		</ul>
	</xsl:template>

	<xsl:template match="testcase">
		<xsl:variable name="status">
			<xsl:call-template name="status">
				<xsl:with-param name="testcases" select="." />
			</xsl:call-template>
		</xsl:variable>
		<li class="status {$status}">
			<xsl:value-of select="@name" />
			<xsl:if test="@description != ''">
				<span class="description"><xsl:value-of select="@description" /></span>
			</xsl:if>
			<xsl:for-each select="requirement">
				<span class="requirement"><xsl:value-of select="@name" /></span>
			</xsl:for-each>
			<xsl:apply-templates select="failure | error | skipped" />
		</li>
	</xsl:template>

	<xsl:template match="skipped">
		<div class="failure">
			<xsl:text>Skipped</xsl:text>
			<xsl:if test="@message">: <xsl:value-of select="@message" /></xsl:if>
			<xsl:if test="normalize-space(.) != ''">: <xsl:value-of select="." /></xsl:if>
		</div>
	</xsl:template>

	<xsl:template match="failure | error">
		<div class="failure">
			<xsl:value-of select="@message" />
			<xsl:if test="../system-err">
				<pre>System error output:<xsl:text>&#10;</xsl:text><code><xsl:value-of select="../system-err" /></code></pre>
			</xsl:if>
			<xsl:if test="../system-out">
				<pre>System standard output:<xsl:text>&#10;</xsl:text><code><xsl:value-of select="../system-out" /></code></pre>
			</xsl:if>
		</div>
	</xsl:template>

</xsl:stylesheet>
