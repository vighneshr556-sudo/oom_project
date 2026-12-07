param([Parameter(Mandatory=$true)][string]$OutputDirectory)
$ErrorActionPreference='Stop'
$OutputDirectory=(Resolve-Path -LiteralPath $OutputDirectory).Path
$docx=Join-Path $OutputDirectory 'OOM_Mini_Project_Report_Train_ETA.docx'
$pdf=Join-Path $OutputDirectory 'OOM_Mini_Project_Report_Train_ETA.pdf'
$word=New-Object -ComObject Word.Application
$word.DisplayAlerts=0
try {
    $doc=$word.Documents.Open($docx)
    try {
        $doc.Repaginate()
        $starts=@()
        foreach ($paragraph in $doc.Paragraphs) {
            if ($paragraph.Range.Text -match '^Chapter [1-6]: ') {
                $start=$paragraph.Range.Duplicate
                $start.Collapse(1)
                $starts+=@([int]$start.Information(1))
            }
        }
        if ($starts.Count -ne 6) { throw "Expected six chapter headings, found $($starts.Count)" }
        $last=$doc.Content.Duplicate
        $last.Collapse(0)
        $lastPage=[int]$last.Information(1)
        for ($i=0; $i -lt 6; $i++) {
            $first=$starts[$i]
            $end=if ($i -eq 5) {$lastPage} else {$starts[$i+1]-1}
            $value=if ($first -eq $end) {"$first"} else {"$first - $end"}
            $cell=$doc.Tables.Item(1).Cell($i+2,3).Range
            $cell.End=$cell.End-1
            $cell.Text=$value
            Write-Output ("Chapter {0} | {1}" -f ($i+1),$value)
        }
        foreach ($field in $doc.Fields) { [void]$field.Update() }
        $doc.Repaginate()
        $doc.Save()
        $doc.ExportAsFixedFormat($pdf,17)
        Write-Output ("Total pages {0}" -f $doc.ComputeStatistics(2))
    } finally {
        $doc.Close(0)
    }
} finally {
    $word.Quit()
}
